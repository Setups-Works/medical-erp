#!/usr/bin/env bash
# Daily PostgreSQL backup (Hub #138 / #374). Custom-format pg_dump + sha256, then optional upload to Azure Blob.
# Config comes from the environment, never from files:
#   PGHOST PGPORT PGUSER PGDATABASE PGPASSWORD   standard libpq variables
#   BACKUP_DIR                                   where dumps are kept locally (default /var/backups/meno)
#   AZURE_STORAGE_ACCOUNT AZURE_STORAGE_CONTAINER   set both to upload (uses `az ... --auth-mode login`, i.e. the VM's managed identity)
#   PG_DUMP                                      pg_dump command (default: pg_dump)
# Retention is applied by retention.py (7 daily, 4 weekly, 3 monthly) after the upload.
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
dir="${BACKUP_DIR:-/var/backups/meno}"
pgdump="${PG_DUMP:-pg_dump}"
: "${PGDATABASE:?PGDATABASE is required}"
mkdir -p "$dir"

stamp="$(date -u +%Y%m%dT%H%M%SZ)"
name="meno-${PGDATABASE}-${stamp}.dump"
tmp="$dir/.${name}.partial"

# Output goes through stdout so PG_DUMP can be a wrapper (e.g. `docker exec -i db pg_dump -U postgres`).
# --no-owner/--no-acl: the restore target has its own roles. A partial file never gets the final name.
$pgdump --format=custom --no-owner --no-acl > "$tmp"
mv "$tmp" "$dir/$name"
( cd "$dir" && sha256sum "$name" > "$name.sha256" 2>/dev/null || shasum -a 256 "$name" > "$name.sha256" )
echo "backup written: $dir/$name"

if [ -n "${AZURE_STORAGE_ACCOUNT:-}" ] && [ -n "${AZURE_STORAGE_CONTAINER:-}" ]; then
  for f in "$name" "$name.sha256"; do
    az storage blob upload --auth-mode login --account-name "$AZURE_STORAGE_ACCOUNT" \
      --container-name "$AZURE_STORAGE_CONTAINER" --name "$f" --file "$dir/$f" --overwrite false --only-show-errors
  done
  echo "uploaded to $AZURE_STORAGE_ACCOUNT/$AZURE_STORAGE_CONTAINER"
fi

python3 "$here/retention.py" --dir "$dir" --apply
