import asyncio
import datetime
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import AsyncMock, patch
import zipfile

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "website"))
from backup_repositories import LocalRepository, RepositoryError
from backup_storage import BackupStorage
import backups


class StorageTests(unittest.IsolatedAsyncioTestCase):
	async def asyncSetUp(self):
		self.root = Path(self.enterContext(tempfile.TemporaryDirectory()))
		self.local = LocalRepository("local", "Local", self.root / "local")
		self.remote = AsyncMock()
		self.remote.id, self.remote.name, self.remote.type = "offsite", "Offsite", "s3"
		self.remote.list.return_value = []
		self.storage = BackupStorage([self.local, self.remote], backups.get_expiration_date)
		await self.storage.initialize()

	def archive(self, name="backup.zip", backup_type="manual", date=None, directory=None):
		path = Path(directory or self.local.path) / name
		with zipfile.ZipFile(path, "w") as archive:
			archive.writestr("description.ini", f"backup.type={backup_type}\nbackup.date={(date or datetime.datetime.now(datetime.timezone.utc)).isoformat()}")
		return path

	async def test_reconciliation_copies_local_archives_and_retries_failed_upload(self):
		path = self.archive()
		self.remote.write.side_effect = RepositoryError("unavailable")
		await self.storage.reconcile()
		self.assertTrue(path.exists())
		self.assertEqual(self.storage.transfers["offsite", path.name], "error")
		self.remote.write.side_effect = None
		await self.storage.reconcile()
		self.assertEqual(self.remote.write.await_count, 2)
		self.assertNotIn(("offsite", path.name), self.storage.transfers)

	async def test_failed_listing_preserves_cached_inventory_with_unknown_availability(self):
		self.archive()
		self.remote.list.return_value = [{"id": "remote.zip", "date": datetime.datetime.now(datetime.timezone.utc), "size": 10, "type": None, "rationale": None}]
		await self.storage.inventory()
		self.remote.list.side_effect = RepositoryError("offsite unavailable")
		inventory = await self.storage.inventory()
		remote = next(entry for entry in inventory["backups"] if entry["id"] == "remote.zip")
		self.assertEqual(remote["repositories"]["offsite"], "unknown")
		self.assertTrue(inventory["errors"])
		await self.storage.reconcile()
		self.remote.write.assert_not_awaited()

	async def test_failed_remote_delete_requires_manual_retry(self):
		path = self.archive()
		self.remote.delete.side_effect = RepositoryError("offsite unavailable")
		with self.assertRaisesRegex(RepositoryError, "offsite unavailable"):
			await self.storage.delete(path.name)
		self.assertFalse(path.exists())
		self.remote.delete.side_effect = None
		await self.storage.reconcile()
		self.remote.delete.assert_awaited_once_with(path.name)
		self.remote.write.assert_not_awaited()
		await self.storage.delete(path.name)
		self.assertEqual(self.remote.delete.await_count, 2)

	async def test_remote_only_retrieve_and_unknown_metadata_retention(self):
		self.remote.list.return_value = [{"id": "remote.zip", "size": 10, "date": datetime.datetime(2000, 1, 1, tzinfo=datetime.timezone.utc), "type": None, "rationale": None}]
		await self.storage.cleanup()
		self.remote.delete.assert_not_awaited()
		await self.storage.retrieve("remote.zip", self.root / "restored")
		self.remote.retrieve.assert_awaited_once()
		self.remote.write.assert_not_awaited()

	async def test_expired_backups_are_removed_from_both_repositories(self):
		path = self.archive(backup_type="automatic", date=datetime.datetime(2000, 1, 1, tzinfo=datetime.timezone.utc))
		await self.storage.cleanup()
		self.assertFalse(path.exists())
		self.remote.delete.assert_awaited_once_with(path.name)

	async def test_remote_automatic_backup_without_recorded_date_is_preserved(self):
		self.remote.list.return_value = [{"id": "remote.zip", "size": 10, "date": datetime.datetime(2000, 1, 1, tzinfo=datetime.timezone.utc), "type": "automatic", "rationale": None, "metadata_date_known": False}]
		await self.storage.cleanup()
		self.remote.delete.assert_not_awaited()

	async def test_expiration_does_not_use_cached_metadata_after_listing_failure(self):
		self.remote.list.return_value = [{"id": "remote.zip", "size": 10, "date": datetime.datetime(2000, 1, 1, tzinfo=datetime.timezone.utc), "type": "automatic", "rationale": None}]
		await self.storage.inventory()
		self.remote.list.side_effect = RepositoryError("offsite unavailable")
		await self.storage.cleanup()
		self.remote.delete.assert_not_awaited()

	async def test_failed_local_delete_leaves_remote_copy_in_place(self):
		path = self.archive()
		with patch.object(self.local, "delete", side_effect=RepositoryError("local storage unavailable")):
			with self.assertRaisesRegex(RepositoryError, "local storage unavailable"):
				await self.storage.delete(path.name)
		self.assertTrue(path.exists())
		self.remote.delete.assert_not_awaited()

	async def test_local_retrieval_remains_available_during_repository_sync(self):
		path = self.archive()
		self.remote.retrieve.side_effect = RepositoryError("unavailable")
		destination = self.root / "retrieved"
		async with self.storage.lock:
			await asyncio.wait_for(self.storage.retrieve(path.name, destination), 1)
		self.assertEqual(destination.read_bytes(), path.read_bytes())
		self.remote.retrieve.assert_not_awaited()

	async def test_cleanup_continues_after_failed_deletion(self):
		first = self.archive("first.zip", backup_type="automatic", date=datetime.datetime(2000, 1, 2, tzinfo=datetime.timezone.utc))
		second = self.archive("second.zip", backup_type="automatic", date=datetime.datetime(2000, 1, 1, tzinfo=datetime.timezone.utc))
		self.remote.delete.side_effect = [RepositoryError("unavailable"), None]
		with self.assertLogs("backup_storage", level="WARNING") as logs:
			await self.storage.cleanup()
		self.assertIn(first.name, logs.output[0])
		self.assertFalse(second.exists())
		self.assertEqual(self.remote.delete.await_count, 2)
