import asyncio
import contextlib
import datetime
import logging
import os
import tempfile

from backup_repositories import RepositoryError, read_description, validate_id

logger = logging.getLogger(__name__)


class BackupStorage:
	"""Coordinate backup copies across configured repositories."""

	def __init__(self, repositories, expiration):
		self.repositories = repositories
		self.local = next((repository for repository in repositories if repository.type == "local"), None)
		self.expiration = expiration
		self.lock = asyncio.Lock()
		self.cache = {}
		self.errors = {}

	async def initialize(self):
		if self.local:
			await asyncio.to_thread(os.makedirs, self.local.path, exist_ok=True)

	#without a local repository, the archive only lives in a temporary folder until it is uploaded
	@contextlib.contextmanager
	def staging_path(self, file_name):
		if self.local:
			yield os.path.join(self.local.path, file_name)
		else:
			with tempfile.TemporaryDirectory(prefix="backup-") as directory:
				yield os.path.join(directory, file_name)

	async def _scan(self, repository):
		try:
			entries = await repository.list()
			self.cache[repository.id] = {entry["id"]: entry for entry in entries}
			self.errors.pop(repository.id, None)
		except RepositoryError as error:
			self.errors[repository.id] = str(error)

	async def inventory(self):
		async with self.lock:
			return await self._inventory()

	async def _inventory(self):
		await asyncio.gather(*(self._scan(repository) for repository in self.repositories))
		merged = {}
		stale_metadata = set()
		#local metadata is authoritative when both copies exist
		for repository in reversed(self.repositories):
			for backup_id, entry in self.cache.get(repository.id, {}).items():
				if backup_id not in merged or repository.type == "local":
					merged[backup_id] = dict(entry)
					if repository.id in self.errors:
						stale_metadata.add(backup_id)
					else:
						stale_metadata.discard(backup_id)
		for backup_id, entry in merged.items():
			entry["expiration_date"] = self.expiration(entry.get("type"), entry.get("date")) if entry.get("metadata_date_known", True) and backup_id not in stale_metadata else None
			entry["metadata_date_known"] = entry.get("metadata_date_known", True) and backup_id not in stale_metadata
			entry["repositories"] = {}
			entry["available"] = False
			for repository in self.repositories:
				if repository.id in self.errors:
					state = "unknown"
				else:
					state = "present" if backup_id in self.cache.get(repository.id, {}) else "missing"
				if state == "present":
					entry["available"] = True
				entry["repositories"][repository.id] = state
		return {
			"repositories": [{"id": repository.id, "name": repository.name, "type": repository.type, "error": self.errors.get(repository.id)} for repository in self.repositories],
			"backups": sorted(merged.values(), key=lambda entry: entry["date"], reverse=True),
			"errors": list(self.errors.values())
		}

	async def _delete(self, backup_id):
		#remove the local copy first so that a failure leaves the backup unchanged
		repositories = sorted(self.repositories, key=lambda repository: repository is not self.local)
		for repository in repositories:
			await repository.delete(backup_id)
			self.cache.get(repository.id, {}).pop(backup_id, None)

	async def delete(self, backup_id):
		validate_id(backup_id)
		async with self.lock:
			await self._delete(backup_id)

	async def retrieve(self, backup_id, destination_path):
		validate_id(backup_id)
		#local downloads do not have to wait for remote operations
		if self.local:
			try:
				await self.local.retrieve(backup_id, destination_path)
				return
			except RepositoryError:
				if len(self.repositories) == 1:
					raise
		async with self.lock:
			for repository in self.repositories:
				if repository is self.local:
					continue
				try:
					await repository.retrieve(backup_id, destination_path)
					return
				except RepositoryError:
					continue
			raise RepositoryError("Backup is absent or its repositories are unavailable")

	async def upload(self, path):
		#copy a new archive to the remote repositories, the local repository already contains it
		remotes = [repository for repository in self.repositories if repository is not self.local]
		if not remotes:
			return
		metadata = read_description(path) or {}
		for repository in remotes:
			try:
				await repository.write(os.path.basename(path), path, metadata)
			except RepositoryError as error:
				if self.local:
					raise RepositoryError(f"Backup is stored locally but could not be copied to {repository.name}") from error
				raise

	async def cleanup(self):
		async with self.lock:
			await self._cleanup()

	async def _cleanup(self):
		inventory = await self._inventory()
		now = datetime.datetime.now(datetime.timezone.utc)
		for entry in inventory["backups"]:
			if entry["expiration_date"] is not None and entry["expiration_date"] <= now:
				try:
					await self._delete(entry["id"])
				except RepositoryError as error:
					logger.warning("Unable to delete expired backup %s: %s", entry["id"], error)
