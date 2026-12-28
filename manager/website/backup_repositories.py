import asyncio
import configparser
import datetime
import os
import re
import shutil
import zipfile
from abc import ABC, abstractmethod

BACKUP_ID = re.compile(r"[A-Za-z0-9_-]+\.zip")


class RepositoryError(Exception):
	"""A repository failure safe to display without exposing connection details."""


def validate_id(backup_id):
	if not BACKUP_ID.fullmatch(backup_id):
		raise RepositoryError("Invalid backup ID")


def read_description(path):
	#read the description file embedded in a backup archive
	#return None if the archive does not contain a valid description
	try:
		with zipfile.ZipFile(path) as archive:
			content = archive.read("description.ini").decode("utf-8")
		#parse ini content, adding a fake DEFAULT section header
		description = configparser.ConfigParser(interpolation=None)
		description.read_string("[DEFAULT]\n" + content)
		values = description["DEFAULT"]
		date = datetime.datetime.fromisoformat(values["backup.date"]) if values.get("backup.date") else None
		return {
			"type": values.get("backup.type"),
			"date": date.replace(tzinfo=datetime.timezone.utc) if date and date.tzinfo is None else date,
			"rationale": values.get("backup.rationale", "").strip('"') or None
		}
	except (OSError, KeyError, ValueError, zipfile.BadZipFile, configparser.Error):
		return None


class BackupRepository(ABC):
	def __init__(self, repository_id, name, repository_type):
		self.id = repository_id
		self.name = name
		self.type = repository_type

	async def _run(self, operation, function, *args):
		try:
			worker = asyncio.create_task(asyncio.to_thread(function, *args))
			try:
				return await asyncio.shield(worker)
			except asyncio.CancelledError:
				#keep caller-owned paths and operation locks alive until the worker stops
				try:
					await worker
				finally:
					raise
		except RepositoryError:
			raise
		except Exception:
			raise RepositoryError(f"Unable to {operation} backups in repository {self.id}") from None

	@abstractmethod
	async def list(self):
		"""Return backup metadata dictionaries without retrieving their archives."""

	@abstractmethod
	async def retrieve(self, backup_id, destination_path):
		"""Copy an archive to a caller-owned destination, raising RepositoryError on failure."""

	@abstractmethod
	async def delete(self, backup_id):
		"""Remove an archive; an already absent archive counts as successfully deleted."""


class LocalRepository(BackupRepository):
	def __init__(self, repository_id, name, path):
		super().__init__(repository_id, name, "local")
		self.path = os.path.abspath(path)

	def _path(self, backup_id):
		validate_id(backup_id)
		path = os.path.join(self.path, backup_id)
		if os.path.islink(path):
			raise RepositoryError("Backup symlinks are not supported")
		return path

	def _list(self):
		result = []
		with os.scandir(self.path) as entries:
			for entry in entries:
				if not BACKUP_ID.fullmatch(entry.name) or not entry.is_file(follow_symlinks=False):
					continue
				stat = entry.stat(follow_symlinks=False)
				metadata = read_description(entry.path) or {}
				result.append({
					"id": entry.name, "size": stat.st_size,
					"date": metadata.get("date") or datetime.datetime.fromtimestamp(stat.st_mtime, datetime.timezone.utc),
					"type": metadata.get("type"), "rationale": metadata.get("rationale"),
					"metadata_date_known": metadata.get("date") is not None
				})
		return result

	async def list(self):
		return await self._run("list", self._list)

	async def retrieve(self, backup_id, destination_path):
		await self._run("retrieve", shutil.copyfile, self._path(backup_id), destination_path)

	def _delete(self, backup_id):
		try:
			os.unlink(self._path(backup_id))
		except FileNotFoundError:
			pass

	async def delete(self, backup_id):
		await self._run("delete", self._delete, backup_id)

