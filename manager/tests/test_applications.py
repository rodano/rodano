import asyncio
from pathlib import Path
import sys
import tempfile
from urllib.parse import urlencode
from unittest.mock import patch

from tornado.testing import AsyncHTTPTestCase, gen_test
from tornado.web import Application

MANAGER = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(MANAGER / "website"))
import applications
import config
import tasks


class BackupEndpointTests(AsyncHTTPTestCase):
	def get_app(self):
		return Application(applications.url_pattern)

	def setUp(self):
		super().setUp()
		self.root = Path(self.enterContext(tempfile.TemporaryDirectory()))
		self.staging = self.root / "staging"
		self.staging.mkdir()
		self.enterContext(patch.object(config, "MAGIC_TOKEN", "test-token"))
		self.enterContext(patch.object(config, "BACKUPS_STORAGE_PATH", str(self.root)))
		self.enterContext(patch.dict(tasks.tasks, restore=None))
		restore_tempfile = self.enterContext(patch.object(applications, "tempfile"))
		restore_tempfile.TemporaryDirectory.side_effect = lambda **kwargs: tempfile.TemporaryDirectory(dir=self.staging, **kwargs)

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
