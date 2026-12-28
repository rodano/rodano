import logging
import asyncio
import os
import signal
from collections import deque
import messaging
import helpers
import config

logger = logging.getLogger(__name__)

#tasks management
tasks = {
	"control" : None,
	"backup" : None,
	"reset" : None,
	"restore" : None
}

def terminate_process(process):
	#scripts and their child commands share a dedicated process group
	os.killpg(process.pid, signal.SIGTERM)

#execute task relying on an external bash script
#finalize runs after a successful script, while the task is still reserved, so its failure is reported as the task result
async def do_task(task, steps, *args, cleanup=None, finalize=None):
	task_state = tasks[task]
	task_id = task_state["id"]
	process = None
	stderr_reader = None
	errors = deque(maxlen=100)
	success = False
	message = {"task" : task, "id" : task_id, "end" : True}

	async def read_errors():
		#drain stderr concurrently so verbose commands cannot block the process
		while chunk := await process.stderr.read(4096):
			errors.append(chunk.decode("utf-8", errors="replace"))

	try:
		messaging.broadcast_task_message({"task" : task, "id" : task_id, "begin" : True})
		#launch process
		logger.info(f"Executing {task} script")
		process = await asyncio.create_subprocess_exec(
			config.get_script_path(task),
			*("" if argument is None else str(argument) for argument in args),
			stdout=asyncio.subprocess.PIPE,
			stderr=asyncio.subprocess.PIPE,
			close_fds=True,
			start_new_session=True
		)
		#link process to task
		task_state["process"] = process
		stderr_reader = asyncio.create_task(read_errors())

		#report to connected clients
		async for raw_line in process.stdout:
			line = raw_line.decode("utf-8", errors="replace").strip()
			if not line:
				continue
			logger.info(line)
			data = {"task" : task, "id" : task_id, "message" : line}
			for index, step in enumerate(steps):
				if step in line:
					data["step"] = index + 1
					if index == len(steps) - 1:
						success = True
					break
			messaging.broadcast_task_message(data)

		await process.wait()
		await stderr_reader
		success = success and process.returncode == 0
		if success and finalize is not None:
			try:
				await finalize()
			except Exception as error:
				success = False
				message["error"] = f"Unable to complete {task}: {error}"
				logger.error(message["error"])
		if success:
			message["message"] = f"End of {task}."
		elif "error" not in message:
			message["error"] = f"Failed to execute {task}. Process exit code is {process.returncode}."
			if errors:
				message["details"] = "".join(errors)
			logger.error(message["error"])
	except asyncio.CancelledError:
		message["error"] = f"Task {task} cancelled."
		raise
	except Exception as error:
		success = False
		logger.exception(f"Unable to execute {task}")
		message["error"] = f"Unable to execute {task}: {error}"
	finally:
		try:
			if process is not None and process.returncode is None:
				try:
					terminate_process(process)
				except ProcessLookupError:
					pass
				await process.wait()
			if stderr_reader is not None:
				await stderr_reader
		finally:
			try:
				if cleanup is not None:
					cleanup()
			except Exception as error:
				success = False
				logger.exception(f"Unable to clean up {task}")
				message["error"] = f"Unable to clean up {task}: {error}"
			finally:
				#free task process
				if tasks[task] is task_state:
					tasks[task] = None
				messaging.broadcast_task_message(message)
	#return success
	return success

class TaskCancel(helpers.AuthenticatedRequestHandler):
	def delete(self, id):
		#find good task
		global tasks
		for task_type, task in tasks.items():
			if task is not None and task["id"] == id:
				#terminate task if it is linked to a process
				if "process" in task:
					try:
						terminate_process(task["process"])
						#do not remove task from task list
						#this will be handled by the code that started the task
						messaging.broadcast_task_message({"task" : task_type, "id" : id, "cancelled" : True, "message" : "Task cancelled."})
						self.write({"message" : "Task cancelled.", "terminated" : False})
					except OSError:
						self.write({"message" : "Task is finishing.", "terminated" : False})
				else:
					self.set_status(409)
					self.write({"error" : "Task is starting. Please retry in a moment."})
				return
		#no task has been found
		self.set_status(404)
		self.write({"error" : f"There is no running task with id {id}."})

url_pattern = [
	(r"/api/task/([a-f0-9\-]{36})", TaskCancel)
]
