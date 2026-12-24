#!/usr/bin/env bash
# Restore a Marunthagam backup into a database (Hub #138 / #374). Run it to prove a backup works, or in a disaster.
#   restore.sh <file.dump> <target-database> [--force]
# Uses the standard PG* variables. It checks the sha256 file when present, refuses a target whose name contains
# "prod" unless --force is given, and creates the database if it does not exist.
set -euo pipefail
file="${1:?usage: restore.sh <file.dump> <target-database> [--force]}"
target="${2:?target database required}"
force="${3:-}"
pgrestore="${PG_RESTORE:-pg_restore}"; psql="${PSQL:-psql}"

case "$target" in *prod*) [ "$force" = "--force" ] || { echo "refusing to restore into '$target' without --force" >&2; exit 2; };; esac
if [ -f "$file.sha256" ]; then
  ( cd "$(dirname "$file")" && { sha256sum -c "$(basename "$file").sha256" 2>/dev/null || shasum -a 256 -c "$(basename "$file").sha256"; } )
fi
$psql -d postgres -tAc "select 1 from pg_database where datname='$target'" | grep -q 1 || $psql -d postgres -c "create database \"$target\""
$pgrestore --no-owner --no-acl --clean --if-exists --dbname="$target" < "$file"
echo "restored $file into $target"
$psql -d "$target" -tAc "select count(*) || ' tables restored' from information_schema.tables where table_schema='public'"
