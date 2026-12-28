import os
from urllib.parse import urlparse

from backup_repositories import LocalRepository, S3Repository


def load_repositories(environ=None):
	"""Build repositories from deployment settings without accessing remote storage."""
	environ = os.environ if environ is None else environ

	def get(key):
		return environ.get(key, "").strip()

	repositories = []
	#an empty path disables the local repository
	local_path = environ.get("BACKUP_LOCAL_PATH", "/tmp/backups").strip()
	if local_path:
		repositories.append(LocalRepository("local", "Local storage", local_path))
	bucket = get("BACKUP_S3_BUCKET")
	if bucket:
		prefix = get("BACKUP_S3_PREFIX").strip("/")
		if not prefix or any(part in (".", "..") for part in prefix.split("/")):
			raise ValueError("BACKUP_S3_PREFIX must identify an instance-specific directory")
		endpoint = get("BACKUP_S3_ENDPOINT_URL")
		if endpoint:
			parsed = urlparse(endpoint)
			if parsed.scheme not in ("http", "https") or not parsed.hostname or parsed.username or parsed.password or parsed.query or parsed.fragment:
				raise ValueError("BACKUP_S3_ENDPOINT_URL must be an HTTP(S) URL without credentials or query parameters")
		access_key, secret_key = get("BACKUP_S3_ACCESS_KEY_ID"), get("BACKUP_S3_SECRET_ACCESS_KEY")
		if bool(access_key) != bool(secret_key):
			raise ValueError("BACKUP_S3_ACCESS_KEY_ID and BACKUP_S3_SECRET_ACCESS_KEY must be provided together")
		options = {}
		if endpoint:
			options["endpoint_url"] = endpoint
		if get("BACKUP_S3_REGION"):
			options["region_name"] = get("BACKUP_S3_REGION")
		if access_key:
			options.update(aws_access_key_id=access_key, aws_secret_access_key=secret_key)
		repositories.append(S3Repository("s3", "S3", bucket, prefix, **options))
	if not repositories:
		raise ValueError("Configure BACKUP_LOCAL_PATH or BACKUP_S3_BUCKET to store backups")
	return repositories
