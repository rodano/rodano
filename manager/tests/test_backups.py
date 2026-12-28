from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import AsyncMock, patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "website"))
import backups
import tasks
from backup_repositories import LocalRepository


class BackupCreationTests(unittest.IsolatedAsyncioTestCase):
	async def test_creation_writes_archive_in_local_repository(self):
		with tempfile.TemporaryDirectory() as directory:
			with patch.object(backups, "repository", LocalRepository("local", "Local", directory)), patch.object(tasks, "do_task", new_callable=AsyncMock, return_value=True) as execute:
				self.assertTrue(await backups.create_backup("manual", "Before maintenance"))
			arguments = execute.await_args.args
			self.assertEqual(Path(arguments[2]).parent, Path(directory))
			self.assertEqual(arguments[3:], ("manual", "Before maintenance"))
