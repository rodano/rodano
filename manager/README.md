# Manager

A web application to manage a Rodano instance. It is designed to run as a sidecar container in a Rodano Docker Compose environment. It can perform the following tasks:
- start and stop the backend service (if the main application runs in a Docker Compose environment)
- display backend service logs (if the main application runs in a Docker Compose environment)
- create and restore backups
- show connected users

## Local use

Although designed as a sidecar container, the manager can also run outside of the Docker Compose environment.

Two setups are supported:
1. The rest of the application runs in Docker. The manager connects to the Docker Compose environment and operates normally.
2. Nothing runs in Docker. The manager runs in degraded mode: it cannot start/stop the backend service or stream its logs, but it can still reach locally running services (backend, database, etc.).

From the `website` folder, install the dependencies:
```
python3 -m venv .venv
source .venv/bin/activate
pip3 install -r requirements.txt
```

Set the required environment variables:
- `MAGIC_TOKEN`: authentication token (required)
- `DEBUG`: enable debug mode to allow backups on non-production instances (default `false`). With Docker Compose, set `DEBUG=true` in the Compose env file and recreate the manager with `docker compose up -d --no-deps manager`.
- `BACKEND_HOST`: backend host (default: `localhost`)
- `BACKEND_PORT`: backend port (default: `8080`)
- `DATABASE_HOST`: database host (default: `localhost`)
- `DATABASE_PORT`: database port (default: `3306`)
- `DATABASE_NAME`: database name (default: `rodano`)
- `DATABASE_USER`: database user (default: `root`)
- `DATABASE_PASSWORD`: database password (default: `root`)
- `USER_CONTENT`: application user content directory (default: `/tmp/user_content`)

The manager defaults to a local repository at `/tmp/backups`. To use another directory, export `BACKUP_REPOSITORIES=local`, `BACKUP_REPOSITORY_LOCAL_TYPE=local`, and `BACKUP_REPOSITORY_LOCAL_PATH` with the desired path.

Then start the server:
```
python server.py
```

## Backups

Backups are ZIP files stored in the configured repositories. Automatic backups are made according to `BACKUP_CRON_EXPRESSION`. By default, they are kept for 7 days, except those made on Wednesday, which are kept for 90 days. Manual backups are never removed automatically.

To override retention and cleanup, set these variables in the Docker Compose env file or export them before starting the manager directly:

| Variable | Default | Purpose |
| --- | --- | --- |
| `BACKUP_CLEANUP_CRON_EXPRESSION` | `0 2 * * *` | Cron schedule for removing expired backups. |
| `BACKUP_MAX_AGE` | `7776000` (90 days) | Maximum age in seconds for any automatic backup. |
| `BACKUP_ROLLOVER_AGE` | `604800` (7 days) | Age in seconds for automatic backups made on other days, capped by the maximum age. |
| `BACKUP_ROLLOVER_DAY` | `Wed` | Weekday whose automatic backups are kept for the maximum age, using a three-letter abbreviation. |

### Backup repositories

Backups can be stored in one local repository, one S3-compatible repository, or both. The **Storage** column shows `Local`, `S3`, or both, and marks unavailable copies or failed transfers. Configure repositories through environment variables passed to the manager container by Docker Compose:

**Local repository (default)**
- `BACKUP_REPOSITORY_LOCAL_TYPE`: `local` — identifies repository type
- `BACKUP_REPOSITORY_LOCAL_NAME`: Display name (e.g., "Local storage")
- `BACKUP_REPOSITORY_LOCAL_PATH`: Path where backups are stored (e.g., `/backups`)

**S3 repository (optional)**
- `BACKUP_REPOSITORY_OFFSITE_TYPE`: `s3` — identifies repository type
- `BACKUP_REPOSITORY_OFFSITE_NAME`: Display name (e.g., "Off-site storage")
- `BACKUP_REPOSITORY_OFFSITE_ENDPOINT_URL`: S3 endpoint URL (leave empty for AWS S3)
- `BACKUP_REPOSITORY_OFFSITE_REGION`: AWS region (e.g., `us-east-1`)
- `BACKUP_REPOSITORY_OFFSITE_BUCKET`: S3 bucket name
- `BACKUP_REPOSITORY_OFFSITE_PREFIX`: Required instance-specific prefix (e.g., `my-study/production/`); use a separate prefix or bucket for each instance
- `BACKUP_REPOSITORY_OFFSITE_ACCESS_KEY_ID`: AWS access key (optional; SDK chain if absent)
- `BACKUP_REPOSITORY_OFFSITE_SECRET_ACCESS_KEY`: AWS secret key

Specify active repositories via `BACKUP_REPOSITORIES` (comma-separated IDs). The tracked `.env` enables `local` with `/backups`; set `BACKUP_REPOSITORIES=local,offsite` and fill in the S3 connection settings to enable both. Use `offsite` alone for S3-only storage. Repository IDs are stable lowercase identifiers; names are display labels. Different IDs require matching environment entries in a Compose override.

The tracked `.env` contains empty credential placeholders. Supply production secrets through the hosting environment, an untracked Compose `--env-file`, or Ansible's `rodano_environment` overrides, rather than committing them. Compose explicitly forwards the documented variables; arbitrary host variables are not automatically passed into the container. Both access key and secret key must be provided together. When omitted, boto3 uses its standard credential chain, such as IAM roles; standard AWS environment variables or credential-file mounts require a Compose override to reach the container. Invalid repository configuration prevents startup; credentials are not returned by the backup API.

Grant the S3 identity `s3:ListBucket` scoped to the instance prefix and `s3:GetObject`, `s3:PutObject`, and `s3:DeleteObject` for its objects. Allow `s3:AbortMultipartUpload` for failed multipart transfers. Buckets must already exist. Prefer HTTPS endpoints.

**Repository operations**

1. **Creation and copying**: Create the ZIP locally, then copy it to S3 after a successful backup. In S3-only mode, create the ZIP in a temporary folder, upload it to S3, then remove it; if the upload fails, the backup fails. Archive creation and repository-copy status are reported separately.
2. **Reconciliation**: At startup and according to `BACKUP_SYNC_CRON_EXPRESSION` (default: `*/15 * * * *`), copy missing local archives to S3. This includes backups created outside the manager. Remote-only archives are preserved, not automatically downloaded.
3. **Retrieval**: Download and restore prefer the local repository and fall back to S3. Retrieved archives use temporary storage that is cleaned after the operation.
4. **Outages**: Repository errors appear in the table; unavailable storage is shown as unknown, not empty. Local backups remain usable. Copy failures are retried on the next reconciliation.
5. **Deletion and retention**: The manager deletes the local ZIP first, then its S3 copy. If a manual deletion fails, the manager reports the error; retry deletion when the repository is available. Automatic expiry uses current metadata, not cached metadata from an unavailable repository. A missing local file alone never deletes its S3 counterpart.
6. **S3 metadata**: Uploaded objects retain backup type, date, and rationale as object metadata. Remote objects without known backup type/date are preserved from automatic expiry. S3 versioning may retain older versions after deletion; configure bucket lifecycle rules separately to remove noncurrent versions and incomplete multipart uploads.

### Standalone scripts

The scripts require Bash, MariaDB client tools, and the standard `tar`, `gzip`, `zip`, and `unzip` utilities. Set the database and `USER_CONTENT` environment variables listed above, then run from the `manager` folder:

```bash
./scripts/backup.sh /path/to/backup.zip manual "Before maintenance"
./scripts/restore.sh /path/to/backup.zip
```

`backup.sh <backup.zip> <type> [rationale]` creates the archive at the exact requested path. Its parent directory must exist and be writable; an existing destination is never overwritten. The archive ID is the output filename without `.zip`. The Python manager chooses the destination for manual and scheduled backups.

Backup working files are stored under `TMPDIR` (default: `/tmp`). Only the ZIP archive is staged in the destination directory.

`restore.sh <backup.zip>` restores the database and/or user content included in the archive and preserves the input file. For a user-content restore, keep the input archive and `TMPDIR` outside `USER_CONTENT`. Restoration replaces the corresponding existing database and user content. Both scripts use unique working directories and clean them up on exit. The manager stages its own restore copy and removes that copy after the task finishes, including failures; stored backups remain untouched.

The backups table of the web interface uses [basic-table](https://github.com/matco/basic-table), whose sources are copied in `website/static/js/basic-table`.

## Tests

After installing the Python dependencies as described in [Local use](#local-use), run from the `manager` folder:

```bash
website/.venv/bin/python -m unittest discover -s tests -v
```

The tests use temporary directories and Python subprocess fixtures; they do not run the backup or restore Bash scripts or require MariaDB.
