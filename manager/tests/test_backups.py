from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import AsyncMock, patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "website"))
import backups
import tasks
from backup_repositories import LocalRepository, RepositoryError
from backup_storage import BackupStorage


class BackupCreationTests(unittest.IsolatedAsyncioTestCase):
	async def test_creation_writes_archive_in_local_repository_then_uploads_it(self):
		with tempfile.TemporaryDirectory() as directory:
			storage = BackupStorage([LocalRepository("local", "Local", directory)], backups.get_expiration_date)
			await storage.initialize()
			with patch.object(backups, "get_storage", new_callable=AsyncMock, return_value=storage), patch.object(tasks, "do_task", new_callable=AsyncMock, return_value=True) as execute, patch.object(storage, "upload", new_callable=AsyncMock) as upload:
				self.assertTrue(await backups.create_backup("manual", "Before maintenance"))
				arguments = execute.await_args.args
				self.assertEqual(Path(arguments[2]).parent, Path(directory))
				self.assertEqual(arguments[3:], ("manual", "Before maintenance"))
				await execute.await_args.kwargs["finalize"]()
				upload.assert_awaited_once_with(arguments[2])

	async def test_creation_without_local_repository_uploads_from_temporary_folder(self):
		remote = AsyncMock()
		remote.id, remote.name, remote.type = "offsite", "Offsite", "s3"
		storage = BackupStorage([remote], backups.get_expiration_date)
		archives = []
		async def execute(task, steps, output_file, *args, finalize):
			archives.append(Path(output_file))
			archives[-1].touch()
			try:
				await finalize()
			except RepositoryError:
				return False
			return True
		with patch.object(backups, "get_storage", new_callable=AsyncMock, return_value=storage), patch.object(tasks, "do_task", side_effect=execute):
			self.assertTrue(await backups.create_backup("automatic", "Scheduled backup"))
			remote.write.side_effect = RepositoryError("upload failed")
			self.assertFalse(await backups.create_backup("automatic", "Scheduled backup"))
		self.assertEqual(remote.write.await_count, 2)
		self.assertEqual(remote.write.await_args.args[:2], (archives[-1].name, str(archives[-1])))
		self.assertFalse(any(archive.parent.exists() for archive in archives))

	async def test_preparation_failure_releases_task(self):
		with patch.object(backups, "get_storage", new_callable=AsyncMock, side_effect=OSError()), patch.dict(tasks.tasks, backup={"id": "test"}), patch("messaging.broadcast_task_message") as broadcast:
			self.assertFalse(await backups.create_backup("manual", "Before maintenance"))
			self.assertIsNone(tasks.tasks["backup"])
			self.assertTrue(broadcast.call_args.args[0]["end"])
