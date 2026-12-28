from pathlib import Path
import sys
import tempfile
import unittest
import zipfile

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "website"))
from backup_repositories import LocalRepository, RepositoryError


class RepositoryTests(unittest.IsolatedAsyncioTestCase):
	def setUp(self):
		self.root = Path(self.enterContext(tempfile.TemporaryDirectory()))
		self.local = LocalRepository("local", "Local", self.root)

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
					await self.local.delete(identifier)
		(self.root / "link.zip").symlink_to(self.root / "missing")
		with self.assertRaises(RepositoryError):
			await self.local.retrieve("link.zip", self.root / "destination")
