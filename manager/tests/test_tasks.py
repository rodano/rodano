import asyncio
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

MANAGER = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(MANAGER / "website"))
import tasks


class TaskTests(unittest.IsolatedAsyncioTestCase):
	async def asyncSetUp(self):
		self.root = Path(self.enterContext(tempfile.TemporaryDirectory()))
		self.script = self.root / "script with 'quotes'.py"
		self.messages = []
		self.enterContext(patch("tasks.messaging.broadcast_task_message", side_effect=self.messages.append))
		self.enterContext(patch("tasks.config.get_script_path", return_value=str(self.script)))
		self.enterContext(patch.dict(tasks.tasks, backup={"id": "test"}))

	def write_script(self, body):
		self.script.write_text(f"#!{sys.executable}\n" + body)
		self.script.chmod(0o755)

	async def test_arguments_reach_process_without_shell_interpretation(self):
		output = self.root / "arguments.json"
		self.write_script("import json, sys\nfrom pathlib import Path\nPath(sys.argv[1]).write_text(json.dumps(sys.argv[2:]))\nprint('Done')\n")
		arguments = ["with spaces", "a'b\"c", "$HOME;", "", None]
		self.assertTrue(await tasks.do_task("backup", ["Done"], output, *arguments))
		self.assertEqual(json.loads(output.read_text()), arguments[:-1] + [""])
		self.assertIsNone(tasks.tasks["backup"])
		self.assertTrue(self.messages[-1]["end"])
		self.assertNotIn("error", self.messages[-1])

	async def test_startup_failure_releases_task_and_cleans_staging(self):
		staging = self.root / "archive.zip"
		staging.touch()
		self.assertFalse(await tasks.do_task("backup", ["Done"], cleanup=staging.unlink))
		self.assertFalse(staging.exists())
		self.assertIsNone(tasks.tasks["backup"])
		self.assertIn("error", self.messages[-1])

	async def test_nonzero_exit_after_success_marker_is_failure(self):
		self.write_script("import sys\nprint('Done')\nsys.exit(1)\n")
		self.assertFalse(await tasks.do_task("backup", ["Done"]))
		self.assertIn("exit code is 1", self.messages[-1]["error"])

	async def test_finalization_failure_is_reported_before_task_release(self):
		self.write_script("print('Done')\n")
		states = []
		async def finalize():
			states.append((tasks.tasks["backup"] is not None, any(message.get("end") for message in self.messages)))
			raise RuntimeError("upload failed")
		self.assertFalse(await tasks.do_task("backup", ["Done"], finalize=finalize))
		self.assertEqual(states, [(True, False)])
		self.assertIsNone(tasks.tasks["backup"])
		self.assertTrue(self.messages[-1]["end"])
		self.assertIn("upload failed", self.messages[-1]["error"])

	async def test_verbose_stderr_is_drained_without_deadlock(self):
		self.write_script("import sys\nsys.stderr.write('x' * 200000)\nprint('Done')\n")
		self.assertTrue(await asyncio.wait_for(tasks.do_task("backup", ["Done"]), 5))

	async def test_cancellation_terminates_child_commands(self):
		self.write_script(
			"import subprocess, sys\n"
			"child = subprocess.Popen([sys.executable, '-c', 'import time; time.sleep(30)'])\n"
			"print('Started', flush=True)\n"
			"child.wait()\n"
		)
		staging = self.root / "archive.zip"
		staging.touch()
		runner = asyncio.create_task(tasks.do_task("backup", ["Done"], cleanup=staging.unlink))
		try:
			async with asyncio.timeout(5):
				while not any(message.get("message") == "Started" for message in self.messages):
					await asyncio.sleep(0.01)
		finally:
			runner.cancel()
			with self.assertRaises(asyncio.CancelledError):
				await asyncio.wait_for(runner, 5)
		self.assertFalse(staging.exists())
		self.assertIsNone(tasks.tasks["backup"])
