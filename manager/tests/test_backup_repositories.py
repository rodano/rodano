import datetime
import json
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import Mock
import zipfile

from botocore.exceptions import ClientError

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "website"))
from backup_configuration import load_repositories
from backup_repositories import LocalRepository, RepositoryError, S3Repository


class ConfigurationTests(unittest.TestCase):
	def settings(self):
		return {"BACKUP_LOCAL_PATH": "", "BACKUP_S3_BUCKET": "backups", "BACKUP_S3_PREFIX": "study/prod"}

	def test_local_repository_uses_configured_path(self):
		repository, = load_repositories({"BACKUP_LOCAL_PATH": "/custom/backups"})
		self.assertEqual(repository.path, "/custom/backups")

	def test_local_and_s3_repositories_are_enabled_together(self):
		repositories = load_repositories(self.settings() | {"BACKUP_LOCAL_PATH": "/backups"})
		self.assertEqual([repository.type for repository in repositories], ["local", "s3"])

	def test_s3_configuration_supports_standard_credential_chain(self):
		repository, = load_repositories(self.settings())
		self.assertEqual(repository.prefix, "study/prod/")
		self.assertEqual(repository._options, {})
		self.assertIsNone(repository._client)

	def test_s3_configuration_passes_explicit_credentials(self):
		repository, = load_repositories(self.settings() | {
			"BACKUP_S3_ACCESS_KEY_ID": "access-key",
			"BACKUP_S3_SECRET_ACCESS_KEY": "secret-key"
		})
		self.assertEqual(repository._options, {
			"aws_access_key_id": "access-key",
			"aws_secret_access_key": "secret-key"
		})

	def test_invalid_repository_configuration_is_rejected(self):
		for changes in ({"BACKUP_S3_BUCKET": ""}, {"BACKUP_S3_PREFIX": "/"}, {"BACKUP_S3_ACCESS_KEY_ID": "secret"}, {"BACKUP_S3_ENDPOINT_URL": "https://user:secret@example.com"}):
			with self.subTest(changes=list(changes)):
				with self.assertRaises(ValueError) as error:
					load_repositories(self.settings() | changes)
				self.assertNotIn("secret@", str(error.exception))


class RepositoryTests(unittest.IsolatedAsyncioTestCase):
	def setUp(self):
		self.root = Path(self.enterContext(tempfile.TemporaryDirectory()))
		self.local = LocalRepository("local", "Local", self.root)
		self.remote = S3Repository("offsite", "S3", "bucket", "study/prod")
		self.client = Mock()
		self.remote._client = self.client
		self.now = datetime.datetime.now(datetime.timezone.utc)

	async def test_local_listing_reads_metadata_and_excludes_symlinks(self):
		with zipfile.ZipFile(self.root / "backup.zip", "w") as archive:
			archive.writestr("description.ini", 'backup.type=manual\nbackup.date=2026-01-01T00:00:00\nbackup.rationale="Before maintenance"')
		(self.root / "link.zip").symlink_to(self.root / "backup.zip")
		(self.root / "ignored.txt").touch()
		entry, = await self.local.list()
		self.assertEqual(entry["type"], "manual")
		self.assertEqual(entry["rationale"], "Before maintenance")
		self.assertIsNotNone(entry["date"].tzinfo)

	async def test_local_retrieve_and_idempotent_delete(self):
		(self.root / "backup.zip").write_bytes(b"archive")
		destination = self.root / "retrieved"
		await self.local.retrieve("backup.zip", destination)
		self.assertEqual(destination.read_bytes(), b"archive")
		await self.local.delete("backup.zip")
		await self.local.delete("backup.zip")
		self.assertFalse((self.root / "backup.zip").exists())

	async def test_repository_rejects_traversal_and_symlinks(self):
		for identifier in ("../escape.zip", "a/b.zip", "backup.zip\n"):
			with self.subTest(identifier=identifier):
				with self.assertRaises(RepositoryError):
					await self.remote.delete(identifier)
		(self.root / "link.zip").symlink_to(self.root / "missing")
		with self.assertRaises(RepositoryError):
			await self.local.retrieve("link.zip", self.root / "destination")

	async def test_s3_lists_pages_and_description_without_downloading_archives(self):
		self.client.get_paginator.return_value.paginate.return_value = [
			{"Contents": [{"Key": "study/prod/first.zip", "Size": 12, "LastModified": self.now}]},
			{"Contents": [{"Key": "study/prod/second.zip", "Size": 13, "LastModified": self.now}, {"Key": "study/prod/nested/skip.zip"}]}
		]
		self.client.head_object.side_effect = [{"Metadata": {"description": json.dumps({"type": "manual", "rationale": "é", "date": self.now.isoformat()})}}, {}]
		entries = await self.remote.list()
		self.assertEqual([entry["id"] for entry in entries], ["first.zip", "second.zip"])
		self.assertEqual(entries[0]["rationale"], "é")
		self.assertIsNone(entries[1]["type"])
		self.client.download_file.assert_not_called()
		self.client.get_paginator.return_value.paginate.assert_called_once_with(Bucket="bucket", Prefix="study/prod/")

	async def test_s3_transfer_metadata_is_ascii_and_retains_description(self):
		await self.remote.write("backup.zip", "/source", {"type": "manual", "date": self.now, "rationale": "État"})
		arguments = self.client.upload_file.call_args
		encoded = arguments.kwargs["ExtraArgs"]["Metadata"]["description"]
		self.assertTrue(encoded.isascii())
		self.assertEqual(json.loads(encoded)["rationale"], "État")
		await self.remote.retrieve("backup.zip", "/destination")
		self.client.download_file.assert_called_once_with("bucket", "study/prod/backup.zip", "/destination")
		await self.remote.delete("backup.zip")
		self.client.delete_object.assert_called_once_with(Bucket="bucket", Key="study/prod/backup.zip")

	async def test_missing_recorded_date_stays_unknown_when_uploaded(self):
		await self.remote.write("backup.zip", "/source", {"type": "automatic", "date": self.now, "metadata_date_known": False})
		encoded = self.client.upload_file.call_args.kwargs["ExtraArgs"]["Metadata"]["description"]
		self.assertIsNone(json.loads(encoded)["date"])

	async def test_s3_errors_are_not_reported_as_empty_inventory_or_leaked(self):
		self.client.get_paginator.side_effect = RuntimeError("credentials-secret")
		with self.assertRaises(RepositoryError) as error, self.assertLogs("backup_repositories", "ERROR") as logs:
			await self.remote.list()
		self.assertNotIn("credentials-secret", str(error.exception))
		self.assertIn("(RuntimeError)", str(error.exception))
		self.assertIn("credentials-secret", "\n".join(logs.output))

	async def test_s3_error_code_is_reported(self):
		self.client.get_paginator.side_effect = ClientError({"Error": {"Code": "AccessDenied", "Message": "https://s3.example.com"}}, "ListObjectsV2")
		with self.assertRaises(RepositoryError) as error, self.assertLogs("backup_repositories", "ERROR"):
			await self.remote.list()
		self.assertIn("(ClientError AccessDenied)", str(error.exception))
		self.assertNotIn("s3.example.com", str(error.exception))
