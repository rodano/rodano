import logging
import uuid
import asyncio
import tasks
import messaging
import config
import datetime
from backup_configuration import load_repositories
from backup_repositories import RepositoryError
from backup_storage import BackupStorage
from apscheduler.triggers.cron import CronTrigger
from apscheduler.schedulers.asyncio import AsyncIOScheduler

logger = logging.getLogger(__name__)
_storage = None
_initialization_lock = asyncio.Lock()

async def get_storage():
	global _storage
	async with _initialization_lock:
		if _storage is None:
			storage = BackupStorage(load_repositories(), get_expiration_date)
			await storage.initialize()
			_storage = storage
	return _storage

async def list_backups():
	return await (await get_storage()).inventory()

async def retrieve(backup_id, destination_path):
	await (await get_storage()).retrieve(backup_id, destination_path)

async def delete(backup_id):
	await (await get_storage()).delete(backup_id)

#run a backup using the same output naming for manual and scheduled tasks
async def create_backup(backup_type, rationale):
	date_file = datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%d-%H-%M-%S-%f")
	try:
		storage = await get_storage()
	except Exception:
		logger.error("Unable to prepare backup repository storage")
		task_state = tasks.tasks["backup"]
		tasks.tasks["backup"] = None
		if task_state:
			messaging.broadcast_task_message({"task": "backup", "id": task_state["id"], "end": True, "error": "Unable to prepare backup repository storage."})
		return False
	#the archive is copied to the remote repositories before the task ends, so a failed copy is reported as the backup result
	with storage.staging_path(f"backup_{date_file}.zip") as output_file:
		return await tasks.do_task("backup", config.BACKUP_STEPS, output_file, backup_type, rationale, finalize=lambda: storage.upload(output_file))

#perform a backup
async def backup():
	#check if a backup task is already running
	if tasks.tasks["backup"] is not None:
		logger.warning("Another backup task is already running, skipping scheduled backup")
		return

	task_id = str(uuid.uuid1())

	#create task
	tasks.tasks["backup"] = {"id": task_id}

	#run task
	asyncio.create_task(
		create_backup("automatic", "Scheduled backup")
	)

#start the periodic backup scheduler
def start_periodic_backups():
	cron = config.BACKUP_CRON_EXPRESSION
	if cron:
		scheduler = AsyncIOScheduler()
		trigger = CronTrigger.from_crontab(cron)

		#add the job to scheduler
		scheduler.add_job(
			func=backup,
			trigger=trigger,
			id="backup_cron_job",
			name="Periodic backup task",
			replace_existing=False,
			executor="default"
		)

		#start the scheduler
		scheduler.start()
		logger.info(f"Periodic backup scheduler started with cron expression {cron}")

#return the date after which a backup will be deleted by the cleanup task, or None if it is kept forever
#only automatic backups expire, manual backups are kept forever
def get_expiration_date(backup_type, backup_date):
	if backup_type != "automatic" or backup_date is None:
		return None
	#backups made on the rollover day are kept until they reach the maximum age, others until they reach the rollover age
	#the day is computed on the date recorded in the backup (in UTC) so the result does not depend on the server timezone
	age = config.BACKUP_MAX_AGE if backup_date.strftime("%a") == config.BACKUP_ROLLOVER_DAY else min(config.BACKUP_ROLLOVER_AGE, config.BACKUP_MAX_AGE)
	return backup_date + datetime.timedelta(seconds=age)

#cleanup expired backups
async def cleanup():
	await (await get_storage()).cleanup()

#start the backup cleanup scheduler
def start_backups_cleanup():
	cron = config.BACKUP_CLEANUP_CRON_EXPRESSION
	scheduler = AsyncIOScheduler()
	trigger = CronTrigger.from_crontab(cron)

	#add the job to scheduler
	scheduler.add_job(
		func=cleanup,
		trigger=trigger,
		id="cleanup_cron_job",
		name="Cleanup backup task",
		replace_existing=False,
		executor="default"
	)

	#start the scheduler
	scheduler.start()
	logger.info(f"Cleanup backup scheduler started with cron expression {cron}")
