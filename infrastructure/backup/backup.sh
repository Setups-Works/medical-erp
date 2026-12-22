#!/usr/bin/env bash
# Daily PostgreSQL backup (Hub #138 / #374). Custom-format pg_dump + sha256, then optional upload to Azure Blob.
# Config comes from the environment, never from files:
#   PGHOST PGPORT PGUSER PGDATABASE PGPASSWORD   standard libpq variables
#   BACKUP_DIR                                   where dumps are kept locally (default /var/backups/meno)
#   AZURE_STORAGE_ACCOUNT AZURE_STORAGE_CONTAINER   set both to upload (uses `az ... --auth-mode login`, i.e. the VM's managed identity)
#   PG_DUMP                                      pg_dump command (default: pg_dump)
#   PSQL                                         psql command used to record the run (default: psql); RECORD_RUN=0 skips it
# Each run is recorded in the table backup_run (V202612231100) so the tenant health page (PLT-40) can show the last good
# backup. Recording is best effort: a failure to record never fails the backup itself.
# Retention is applied by retention.py (7 daily, 4 weekly, 3 monthly) after the upload.
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
dir="${BACKUP_DIR:-/var/backups/meno}"
pgdump="${PG_DUMP:-pg_dump}"
: "${PGDATABASE:?PGDATABASE is required}"
psql_cmd="${PSQL:-psql}"
started="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
size=""
uploaded=false
mkdir -p "$dir"

# record_run STATUS [MESSAGE]: one row in backup_run. Values are passed as psql variables, never spliced into the SQL.
record_run() {
  [ "${RECORD_RUN:-1}" = "1" ] || return 0
  $psql_cmd -X -q -v ON_ERROR_STOP=1 -v status="$1" -v started="$started" -v size="$size" -v uploaded="$uploaded" -v msg="${2:-}" <<'SQL' >/dev/null 2>&1 || echo "warning: could not record the backup run" >&2
insert into backup_run (status, started_at, finished_at, size_bytes, uploaded, message)
values (:'status', :'started'::timestamptz, now(), nullif(:'size', '')::bigint, :'uploaded'::boolean, nullif(:'msg', ''));
SQL
}
# An error before the end records a failed run (and still exits with the error).
trap 'record_run FAILED "The backup stopped with an error."' ERR

stamp="$(date -u +%Y%m%dT%H%M%SZ)"
name="meno-${PGDATABASE}-${stamp}.dump"
tmp="$dir/.${name}.partial"

# Output goes through stdout so PG_DUMP can be a wrapper (e.g. `docker exec -i db pg_dump -U postgres`).
# --no-owner/--no-acl: the restore target has its own roles. A partial file never gets the final name.
$pgdump --format=custom --no-owner --no-acl > "$tmp"
mv "$tmp" "$dir/$name"
size="$(wc -c < "$dir/$name" | tr -d ' ')"
( cd "$dir" && sha256sum "$name" > "$name.sha256" 2>/dev/null || shasum -a 256 "$name" > "$name.sha256" )
echo "backup written: $dir/$name"

if [ -n "${AZURE_STORAGE_ACCOUNT:-}" ] && [ -n "${AZURE_STORAGE_CONTAINER:-}" ]; then
  for f in "$name" "$name.sha256"; do
    az storage blob upload --auth-mode login --account-name "$AZURE_STORAGE_ACCOUNT" \
      --container-name "$AZURE_STORAGE_CONTAINER" --name "$f" --file "$dir/$f" --overwrite false --only-show-errors
  done
  uploaded=true
  echo "uploaded to $AZURE_STORAGE_ACCOUNT/$AZURE_STORAGE_CONTAINER"
fi

# Recorded before the retention step: the backup itself is done, and a retention problem is not a failed backup.
trap - ERR
record_run SUCCEEDED
python3 "$here/retention.py" --dir "$dir" --apply
