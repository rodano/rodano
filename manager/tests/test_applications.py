import asyncio
import json
from pathlib import Path
import sys
import tempfile
from urllib.parse import urlencode
from unittest.mock import AsyncMock, patch

from tornado.testing import AsyncHTTPTestCase, gen_test
from tornado.web import Application

MANAGER = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(MANAGER / "website"))
import applications
import config
import tasks
import backups
from backup_repositories import LocalRepository
from backup_storage import BackupStorage


class BackupEndpointTests(AsyncHTTPTestCase):
	def get_app(self):
		return Application(applications.url_pattern)

	def setUp(self):
		super().setUp()
		self.root = Path(self.enterContext(tempfile.TemporaryDirectory()))
		self.staging = self.root / "staging"
		self.staging.mkdir()
		self.enterContext(patch.object(config, "MAGIC_TOKEN", "test-token"))
		storage = BackupStorage([LocalRepository("local", "Local", self.root)], backups.get_expiration_date)
		self.io_loop.run_sync(storage.initialize)
		self.enterContext(patch.object(backups, "_storage", storage))
		self.enterContext(patch.dict(tasks.tasks, restore=None))
		restore_tempfile = self.enterContext(patch.object(applications, "tempfile"))
		restore_tempfile.TemporaryDirectory.side_effect = lambda **kwargs: tempfile.TemporaryDirectory(dir=self.staging, **kwargs)

	@gen_test
	async def test_inventory_exposes_repository_columns_without_credentials(self):
		response = await self.http_client.fetch(self.get_url("/api/backups"), headers={"Authorization": "Bearer test-token"})
		inventory = json.loads(response.body)
		self.assertEqual(inventory["repositories"], [{"id": "local", "name": "Local", "type": "local", "error": None}])

	@gen_test
	async def test_remote_download_streams_archive_and_cleans_temporary_copy(self):
		async def retrieve(identifier, destination):
			self.assertEqual(identifier, "remote.zip")
			Path(destination).write_bytes(b"remote archive")

		with patch.object(backups, "retrieve", side_effect=retrieve):
			response = await self.http_client.fetch(self.get_url("/api/backups/remote.zip"), headers={"Authorization": "Bearer test-token"})
		self.assertEqual(response.body, b"remote archive")
		self.assertEqual(response.headers["Content-Type"], "application/zip")
		self.assertEqual(list(self.staging.iterdir()), [])

	@gen_test
	async def test_invalid_backup_id_is_rejected_before_repository_access(self):
		for method, operation in (("GET", "retrieve"), ("DELETE", "delete")):
			with self.subTest(method=method), patch.object(backups, operation) as repository_operation:
				response = await self.http_client.fetch(self.get_url("/api/backups/not-a-zip"), method=method, headers={"Authorization": "Bearer test-token"}, raise_error=False)
				self.assertEqual(response.code, 400)
				repository_operation.assert_not_called()

	@gen_test
	async def test_too_long_rationale_is_rejected_before_backup(self):
		with patch.dict(tasks.tasks, backup=None), patch.object(backups, "create_backup") as create_backup:
			response = await self.http_client.fetch(self.get_url("/api/backup"), method="POST", body=urlencode({"rationale": "a" * 201}), headers={"Authorization": "Bearer test-token"}, raise_error=False)
			self.assertNotEqual(response.code, 200)
			self.assertIsNone(tasks.tasks["backup"])
			create_backup.assert_not_called()

	@gen_test
	async def test_failed_delete_reports_that_copies_may_remain(self):
		with patch.object(backups, "delete", side_effect=backups.RepositoryError("Repository unavailable")):
			response = await self.http_client.fetch(self.get_url("/api/backups/remote.zip"), method="DELETE", headers={"Authorization": "Bearer test-token"}, raise_error=False)
		self.assertEqual(response.code, 503)
		self.assertIn("Some copies may remain", json.loads(response.body)["error"])

	@gen_test
	async def test_remote_restore_preparation_failure_releases_task(self):
		with patch.object(backups, "retrieve", new_callable=AsyncMock, side_effect=backups.RepositoryError("Repository unavailable")), patch.object(tasks, "do_task", new_callable=AsyncMock) as execute:
			response = await self.post_restore("remote.zip")
		self.assertEqual(response.code, 503)
		self.assertIsNone(tasks.tasks["restore"])
		self.assertEqual(list(self.staging.iterdir()), [])
		execute.assert_not_awaited()

	@gen_test
	async def test_s3_only_restore_retrieves_archive_before_running_script(self):
		async def retrieve(identifier, destination):
			Path(destination).write_bytes(b"remote backup")

		script = self.root / "remote-restore.sh"
		script.write_text(
			f"#!{sys.executable}\n"
			"from pathlib import Path\n"
			"import sys\n"
			"if Path(sys.argv[1]).read_bytes() != b'remote backup':\n"
			"    sys.exit(1)\n"
			"print('Application restored successfully')\n"
		)
		script.chmod(0o755)
		with patch.object(backups, "retrieve", side_effect=retrieve), patch.object(config, "get_script_path", return_value=str(script)), patch("tasks.messaging.broadcast_task_message") as broadcast:
			response = await self.post_restore("remote.zip")
			self.assertEqual(response.code, 200)
			async with asyncio.timeout(5):
				while tasks.tasks["restore"] is not None:
					await asyncio.sleep(0.01)
			self.assertNotIn("error", broadcast.call_args.args[0])
		self.assertEqual(list(self.staging.iterdir()), [])

	async def post_restore(self, file):
		return await self.http_client.fetch(
			self.get_url("/api/restore"),
			method="POST",
			headers={"Authorization": "Bearer test-token"},
			body=urlencode({"type": "backup", "file": file}),
			raise_error=False,
		)

	@gen_test
	async def test_invalid_restore_does_not_reserve_task_or_stage_file(self):
		response = await self.post_restore("not a backup.zip")
		self.assertEqual(response.code, 400)
		self.assertIsNone(tasks.tasks["restore"])
		self.assertEqual(list(self.staging.iterdir()), [])

	@gen_test
	async def test_failed_restore_preserves_stored_backup_and_cleans_staging(self):
		original = self.root / "stored.zip"
		original.write_bytes(b"stored backup")
		script = self.root / "restore.sh"
		script.write_text(
			f"#!{sys.executable}\n"
			"from pathlib import Path\n"
			"import sys\n"
			"if Path(sys.argv[1]).read_bytes() != b'stored backup':\n"
			"    sys.exit(1)\n"
			"sys.exit(42)\n"
		)
		script.chmod(0o755)
		with patch.object(config, "get_script_path", return_value=str(script)), patch("tasks.messaging.broadcast_task_message") as broadcast:
			response = await self.post_restore(original.name)
			self.assertEqual(response.code, 200)
			async with asyncio.timeout(5):
				while tasks.tasks["restore"] is not None:
					await asyncio.sleep(0.01)
			self.assertIn("exit code is 42", broadcast.call_args.args[0]["error"])
		self.assertEqual(original.read_bytes(), b"stored backup")
		self.assertEqual(list(self.staging.iterdir()), [])
