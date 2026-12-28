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
- `DEBUG`: enable debug mode to allow backups on non-production instances (default `false`)
- `BACKEND_HOST`: backend host (default: `localhost`)
- `BACKEND_PORT`: backend port (default: `8080`)
- `DATABASE_HOST`: database host (default: `localhost`)
- `DATABASE_PORT`: database port (default: `3306`)
- `DATABASE_NAME`: database name (default: `rodano`)
- `DATABASE_USER`: database user (default: `root`)
- `DATABASE_PASSWORD`: database password (default: `root`)
- `USER_CONTENT`: application user content directory (default: `/tmp/user_content`)

The manager stores backups in `/tmp/backups`. To use another directory, export `BACKUP_LOCAL_PATH` with the desired path.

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

Backups are stored in a local repository, an S3-compatible repository, or both. The **Storage** column of the backups table shows where each backup is available.

The local repository is enabled when `BACKUP_LOCAL_PATH` is set, and the S3 repository when `BACKUP_S3_BUCKET` is set. By default, Docker Compose enables only the local repository. To also copy backups to S3, uncomment the `BACKUP_S3_*` examples in `.env`; to store backups in S3 only, also set an empty `BACKUP_LOCAL_PATH`.

| Variable | Description |
|---|---|
| `BACKUP_LOCAL_PATH` | Storage path in the container (default with Docker Compose: `/backups`, the `backups` volume) |
| `BACKUP_S3_ENDPOINT_URL` | S3 endpoint URL; leave empty for AWS S3 |
| `BACKUP_S3_REGION` | Region, e.g. `eu-central-1` |
| `BACKUP_S3_BUCKET` | Existing bucket name |
| `BACKUP_S3_PREFIX` | Required prefix specific to the instance, e.g. `my-study/production/` |
| `BACKUP_S3_ACCESS_KEY_ID` | Access key; leave empty with the secret key to use the boto3 credential chain (e.g. IAM role) |
| `BACKUP_S3_SECRET_ACCESS_KEY` | Secret key, required with the access key |

Grant the S3 identity `s3:ListBucket` scoped to the instance prefix and `s3:GetObject`, `s3:PutObject`, and `s3:DeleteObject` for its objects. Allow `s3:AbortMultipartUpload` for failed multipart transfers. Buckets must already exist.

**Repository operations**

- **Creation and copying**: The backup creates the ZIP in the local repository, then copies it to S3 before reporting its result. If the copy fails, the backup reports an error and the ZIP remains available locally; the next backup is copied normally. In S3-only mode, the ZIP is created in a temporary folder, uploaded to S3, then removed. Backups created outside the manager, or before S3 was enabled, are not copied to S3.
- **Retrieval**: Download and restore prefer the local repository and fall back to S3. Retrieved archives use temporary storage that is cleaned after the operation.
- **Outages**: Repository errors appear in the table; unavailable storage is shown as unknown, not empty. Local backups remain usable.
- **Deletion and retention**: The manager deletes the local ZIP first, then its S3 copy. If a manual deletion fails, the manager reports the error; retry deletion when the repository is available. Automatic expiry uses current metadata, not cached metadata from an unavailable repository. A missing local file alone never deletes its S3 counterpart.
- **S3 metadata**: Uploaded objects retain backup type, date, and rationale as object metadata. Remote objects without known backup type/date are preserved from automatic expiry. S3 versioning may retain older versions after deletion; configure bucket lifecycle rules separately to remove noncurrent versions and incomplete multipart uploads.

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
