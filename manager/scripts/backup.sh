#!/usr/bin/env bash

#retrieve parameters
OUTPUT_FILE=${1:-}
TYPE=${2:-}
RATIONALE=${3:-}

#check parameters
if [[ $# -lt 2 || $# -gt 3 || -z $OUTPUT_FILE || -z $TYPE ]]
then
	echo "Usage: backup.sh <backup.zip> <type> [rationale]" >&2
	exit 1
fi

#fail if a variable is referenced before being set or if a command fails
set -u -e -o pipefail

output_parent=$(realpath -e -- "$(dirname -- "$OUTPUT_FILE")")
OUTPUT_FILE="$output_parent/$(basename -- "$OUTPUT_FILE")"
if [[ -e $OUTPUT_FILE || -L $OUTPUT_FILE || ! -d $output_parent || ! -w $output_parent ]]
then
	echo "Backup destination must be a new file in a writable directory: $OUTPUT_FILE" >&2
	exit 1
fi

#retrieve environment variables
DATABASE_HOST=${DATABASE_HOST:-"localhost"}
DATABASE_PORT=${DATABASE_PORT:-3306}
DATABASE_USER=${DATABASE_USER:-"root"}
DATABASE_PASSWORD=${DATABASE_PASSWORD:-"root"}
DATABASE_NAME=${DATABASE_NAME:-"rodano"}

USER_CONTENT=${USER_CONTENT:-"/tmp/user_content"}

if [[ ! -d $USER_CONTENT || ! -r $USER_CONTENT ]]
then
	echo "User content directory is not readable: $USER_CONTENT" >&2
	exit 1
fi

#generate backup id
backup_id=$(basename -- "$OUTPUT_FILE" .zip)

#prepare a dedicated directory to build the backup
backup_build_dir=$(mktemp -d -- "${TMPDIR:-/tmp}/backup.XXXXXX")
cleanup_dirs=("$backup_build_dir")
trap 'rm -rf -- "${cleanup_dirs[@]}"' EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

#generate data backup file
echo "Creating data backup..."
backup_data="$backup_build_dir/data.tar.gz"

#compress files
tar -zcvf "$backup_data" -C "${USER_CONTENT}" .

#generate database backup sha1sum
backup_data_sha1=$(sha1sum "$backup_data" | awk '{print $1}')

#generate database backup file
echo "Creating database backup..."
backup_db="$backup_build_dir/database.sql"

#build database connection parameters
mariadb_connection_arguments=("-h$DATABASE_HOST" "-P$DATABASE_PORT" "-u$DATABASE_USER" "-p$DATABASE_PASSWORD")

#retrieve tables to dump
#the goal is to exclude the views from the dump (they will re-created by kv anyway)
#this is because mariadb-dump hard-codes the name of the database in the SQL code of the views in the resulting file
#when views are in the dump, it's not possible to import the dump in a database with a different name
mariadb_tables_arguments=("${mariadb_connection_arguments[@]}")
mariadb_tables_arguments+=("-s" "-r" "-N" "-e")
mariadb_tables_arguments+=("select table_name from information_schema.tables where table_schema = '$DATABASE_NAME' and table_type != 'VIEW'")
#capture the exit status before parsing the table list
mariadb "${mariadb_tables_arguments[@]}" > "$backup_build_dir/tables"
mapfile -t tables < "$backup_build_dir/tables"

#build mariadb dump arguments
mariadb_dump_arguments=("${mariadb_connection_arguments[@]}")
mariadb_dump_arguments+=("--single-transaction" "--quick" "--hex-blob" "--order-by-primary" "--triggers" "--add-drop-trigger" "--routines")
mariadb_dump_arguments+=("$DATABASE_NAME")
mariadb_dump_arguments+=("${tables[@]}")

#dump database
mariadb-dump "${mariadb_dump_arguments[@]}" > "$backup_db"

#generate database backup sha1sum
backup_db_sha1=$(sha1sum "$backup_db" | awk '{print $1}')

#compress backup
gzip --best "$backup_db"

#generate backup description file
echo "Creating backup description..."
backup_description="$backup_build_dir/description.ini"

#build backup properties file
{
	echo "backup.id=$backup_id"
	echo "backup.db.sha1=$backup_db_sha1"
	echo "backup.data.sha1=$backup_data_sha1"
	echo "backup.date=$(date -u +%Y-%m-%dT%H:%M:%S%z)"
	echo "backup.type=$TYPE"
} > "$backup_description"
[[ -n $RATIONALE ]] && echo "backup.rationale=\"$RATIONALE\"" >> "$backup_description"


#build final package
echo "Creating backup package..."
#stage only the ZIP on the destination filesystem for atomic publication
backup_publish_dir=$(mktemp -d -- "$output_parent/.backup.XXXXXX")
cleanup_dirs+=("$backup_publish_dir")
backup_package="$backup_publish_dir/backup.zip"
zip -j "$backup_package" "$backup_build_dir/description.ini" "$backup_build_dir/database.sql.gz" "$backup_build_dir/data.tar.gz"

#store the backup at the requested destination
echo "Moving backup package..."
#link publishes a complete file and fails if another writer created the destination
ln -T -- "$backup_package" "$OUTPUT_FILE"

#this is the end
echo "Application backed up successfully."
exit 0
