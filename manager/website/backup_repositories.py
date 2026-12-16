import asyncio
import configparser
import datetime
import json
import os
import re
import shutil
import tempfile
import threading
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
	async def write(self, backup_id, source_path, metadata):
		"""Store a completed archive from source_path with its description metadata."""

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

	def _write(self, backup_id, source_path):
		path = self._path(backup_id)
		with tempfile.NamedTemporaryFile(dir=self.path, prefix=".backup-", delete=False) as staging:
			staged_path = staging.name
		try:
			shutil.copyfile(source_path, staged_path)
			os.link(staged_path, path)
		finally:
			os.unlink(staged_path)

	async def write(self, backup_id, source_path, metadata):
		await self._run("write", self._write, backup_id, source_path)

	async def retrieve(self, backup_id, destination_path):
		await self._run("retrieve", shutil.copyfile, self._path(backup_id), destination_path)

	def _delete(self, backup_id):
		try:
			os.unlink(self._path(backup_id))
		except FileNotFoundError:
			pass

	async def delete(self, backup_id):
		await self._run("delete", self._delete, backup_id)


class S3Repository(BackupRepository):
	def __init__(self, repository_id, name, bucket, prefix, **options):
		super().__init__(repository_id, name, "s3")
		self.bucket = bucket
		self.prefix = prefix.strip("/") + "/"
		self._options = options
		self._client = None
		self._client_lock = threading.Lock()

	def _get_client(self):
		with self._client_lock:
			if self._client is None:
				import boto3
				from botocore.config import Config
				self._client = boto3.client("s3", config=Config(connect_timeout=5, read_timeout=30, retries={"max_attempts": 2}), **self._options)
		return self._client

	def _key(self, backup_id):
		validate_id(backup_id)
		return self.prefix + backup_id

	def _list(self):
		client = self._get_client()
		result = []
		for page in client.get_paginator("list_objects_v2").paginate(Bucket=self.bucket, Prefix=self.prefix):
			for item in page.get("Contents", []):
				backup_id = item["Key"][len(self.prefix):]
				if not BACKUP_ID.fullmatch(backup_id):
					continue
				head = client.head_object(Bucket=self.bucket, Key=item["Key"])
				try:
					metadata = json.loads(head.get("Metadata", {}).get("description", "{}"))
					date = datetime.datetime.fromisoformat(metadata["date"]) if metadata.get("date") else None
				except (ValueError, TypeError, AttributeError):
					metadata, date = {}, None
				result.append({
					"id": backup_id, "size": item["Size"],
					"date": (date.replace(tzinfo=datetime.timezone.utc) if date and date.tzinfo is None else date) or item["LastModified"],
					"type": metadata.get("type"), "rationale": metadata.get("rationale"),
					"metadata_date_known": date is not None
				})
		return result

	async def list(self):
		return await self._run("list", self._list)

	def _write(self, backup_id, source_path, metadata):
		description = {key: metadata.get(key) for key in ("type", "date", "rationale")}
		if not metadata.get("metadata_date_known", True):
			description["date"] = None
		if description["date"] is not None:
			description["date"] = description["date"].isoformat()
		encoded = json.dumps(description, ensure_ascii=True, separators=(",", ":"))
		#S3 user metadata is limited to 2 KiB; the ZIP retains the complete rationale
		if len(encoded.encode("ascii")) > 1800:
			description["rationale"] = None
			encoded = json.dumps(description, ensure_ascii=True, separators=(",", ":"))
		self._get_client().upload_file(source_path, self.bucket, self._key(backup_id), ExtraArgs={"Metadata": {"description": encoded}})

	async def write(self, backup_id, source_path, metadata):
		await self._run("write", self._write, backup_id, source_path, metadata)

	async def retrieve(self, backup_id, destination_path):
		key = self._key(backup_id)
		await self._run("retrieve", lambda: self._get_client().download_file(self.bucket, key, destination_path))

	async def delete(self, backup_id):
		key = self._key(backup_id)
		await self._run("delete", lambda: self._get_client().delete_object(Bucket=self.bucket, Key=key))
