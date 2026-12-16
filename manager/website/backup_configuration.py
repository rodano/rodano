import os
import re
from urllib.parse import urlparse

from backup_repositories import LocalRepository, S3Repository


def load_repositories(environ=None):
	"""Build repositories from deployment settings without accessing remote storage."""
	environ = os.environ if environ is None else environ
	if "BACKUP_REPOSITORIES" not in environ:
		return [LocalRepository("local", "Local storage", "/tmp/backups")]
	identifiers = [value.strip() for value in environ["BACKUP_REPOSITORIES"].split(",")]
	if not identifiers or len(set(identifiers)) != len(identifiers) or any(not re.fullmatch(r"[a-z][a-z0-9_]*", value) for value in identifiers):
		raise ValueError("BACKUP_REPOSITORIES must contain unique lowercase repository IDs")
	repositories = []
	for identifier in identifiers:
		prefix = f"BACKUP_REPOSITORY_{identifier.upper()}_"

		def get(key):
			return environ.get(prefix + key, "").strip()

		def required(key):
			value = get(key)
			if not value:
				raise ValueError(f"{prefix}{key} is required")
			return value

		repository_type = required("TYPE")
		name = get("NAME") or identifier
		if repository_type == "local":
			repository = LocalRepository(identifier, name, required("PATH"))
		elif repository_type == "s3":
			bucket = required("BUCKET")
			object_prefix = required("PREFIX").strip("/")
			if not object_prefix or any(part in (".", "..") for part in object_prefix.split("/")):
				raise ValueError(f"{prefix}PREFIX must identify an instance-specific directory")
			endpoint = get("ENDPOINT_URL")
			if endpoint:
				parsed = urlparse(endpoint)
				if parsed.scheme not in ("http", "https") or not parsed.hostname or parsed.username or parsed.password or parsed.query or parsed.fragment:
					raise ValueError(f"{prefix}ENDPOINT_URL must be an HTTP(S) URL without credentials or query parameters")
			access_key, secret_key, session_token = get("ACCESS_KEY_ID"), get("SECRET_ACCESS_KEY"), get("SESSION_TOKEN")
			if bool(access_key) != bool(secret_key) or (session_token and not access_key):
				raise ValueError(f"Repository {identifier} requires both access key and secret key for explicit credentials")
			options = {}
			if endpoint:
				options["endpoint_url"] = endpoint
			if get("REGION"):
				options["region_name"] = get("REGION")
			if access_key:
				options.update(aws_access_key_id=access_key, aws_secret_access_key=secret_key)
				if session_token:
					options["aws_session_token"] = session_token
			repository = S3Repository(identifier, name, bucket, object_prefix, **options)
		else:
			raise ValueError(f"Unsupported repository type for {identifier}")
		if any(existing.type == repository.type for existing in repositories):
			raise ValueError("Configure at most one local repository and one S3 repository")
		repositories.append(repository)
	return repositories
