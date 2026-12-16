#!/usr/bin/env bash

#retrieve parameters
RESTORE_FILE=${1:-}

#check parameters
if [[ $# -ne 1 || -z $RESTORE_FILE || ! -f $RESTORE_FILE || ! -r $RESTORE_FILE ]]
then
	echo "Usage: restore.sh <backup.zip>" >&2
	exit 1
fi

#fail if a variable is referenced before being set or if a command fails
set -u -e -o pipefail

RESTORE_FILE=$(realpath -e -- "$RESTORE_FILE")

#retrieve parameters
DATABASE_HOST=${DATABASE_HOST:-"localhost"}
DATABASE_PORT=${DATABASE_PORT:-3306}
DATABASE_USER=${DATABASE_USER:-"root"}
DATABASE_PASSWORD=${DATABASE_PASSWORD:-"root"}
DATABASE_NAME=${DATABASE_NAME:-"rodano"}

USER_CONTENT=${USER_CONTENT:-"/tmp/user_content"}

#prepare a dedicated directory to build the backup
backup_build_dir=$(mktemp -d "${TMPDIR:-/tmp}/restore.XXXXXX")
trap 'rm -rf -- "$backup_build_dir"' EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

#extract restore file
#extract only known components, without accepting paths or links from the ZIP
unzip -t "$RESTORE_FILE" > /dev/null
unzip -Z1 "$RESTORE_FILE" > "$backup_build_dir/entries"
backup_db="$backup_build_dir/database.sql.gz"
backup_data="$backup_build_dir/data.tar.gz"
for component in database.sql.gz data.tar.gz
do
	if grep -Fxq "$component" "$backup_build_dir/entries"
	then
		unzip -p "$RESTORE_FILE" "$component" > "$backup_build_dir/$component"
	fi
done

#a backup may contain the database, the data, or both
#abort if neither is present
if [[ ! -f $backup_db && ! -f $backup_data ]]
then
	echo "Backup archive contains neither a database dump nor a data archive." >&2
	exit 1
fi

#validate both components before changing the database or user content
if [[ -f $backup_db ]]
then
	gzip -t "$backup_db"
fi
if [[ -f $backup_data ]]
then
	tar -tzf "$backup_data" > /dev/null
	if [[ ! -d $USER_CONTENT || ! -w $USER_CONTENT || $(realpath -e -- "$USER_CONTENT") == / ]]
	then
		echo "User content must be a writable directory other than the filesystem root." >&2
		exit 1
	fi
	content_path=$(realpath -e -- "$USER_CONTENT")
	USER_CONTENT=$content_path
	working_path=$(realpath -e -- "$backup_build_dir")
	if [[ $RESTORE_FILE == "$content_path/"* || $working_path == "$content_path/"* ]]
	then
		echo "Restore input and working directory must be outside the user content directory." >&2
		exit 1
	fi
fi

#restore database (if included in the backup)
if [[ -f $backup_db ]]
then
	mariadb_connection_arguments=("-h$DATABASE_HOST" "-P$DATABASE_PORT" "-u$DATABASE_USER" "-p$DATABASE_PASSWORD")

	echo "Deleting current database..."
	mariadb_command_arguments=("${mariadb_connection_arguments[@]}")
	mariadb_command_arguments+=("-e" "DROP DATABASE IF EXISTS $DATABASE_NAME")
	mariadb "${mariadb_command_arguments[@]}"

	echo "Creating new database..."
	mariadb_command_arguments=("${mariadb_connection_arguments[@]}")
	mariadb_command_arguments+=("-e" "CREATE DATABASE $DATABASE_NAME")
	mariadb "${mariadb_command_arguments[@]}"

	echo "Importing database..."
	mariadb_command_arguments=("${mariadb_connection_arguments[@]}")
	mariadb_command_arguments+=("$DATABASE_NAME")
	gunzip < "$backup_db" | mariadb "${mariadb_command_arguments[@]}"
else
	echo "No database dump in backup, skipping database restore."
fi

#restore data (if included in the backup)
if [[ -f $backup_data ]]
then
	echo "Deleting current data..."
	#remove hidden entries as well, preserving the directory itself
	find "$USER_CONTENT" -mindepth 1 -maxdepth 1 -exec rm -rf -- {} +

	echo "Importing data..."
	tar -zxvf "$backup_data" -C "$USER_CONTENT"
else
	echo "No data archive in backup, skipping data restore."
fi

#this is the end
echo "Application restored successfully."
exit 0
