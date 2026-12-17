#!/usr/bin/env bash
# Reset synthetic staging data (Hub #139): retire the seed tenants, optionally seed a fresh one.
#   MENO_ENV=staging PGHOST=… PGUSER=… PGDATABASE=… PGPASSWORD=… reset-staging.sh [--yes] [--seed <api-url>]
# Without --yes it only lists the seed tenants (dry run). Refuses unless MENO_ENV is local or staging and the database
# name does not contain "prod". It never touches tenants that have no @seed.example user, and never deletes audit tables.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
psql="${PSQL:-psql}"
yes=""; api=""
while [ $# -gt 0 ]; do
  case "$1" in --yes) yes=1;; --seed) api="${2:?--seed needs an API url}"; shift;; *) echo "unknown argument $1" >&2; exit 2;; esac
  shift
done
case "${MENO_ENV:-}" in local|staging) ;; *) echo "refusing: set MENO_ENV=local or MENO_ENV=staging" >&2; exit 2;; esac
: "${PGDATABASE:?PGDATABASE is required}"
case "$PGDATABASE" in *prod*) echo "refusing: database name contains 'prod'" >&2; exit 2;; esac

if [ -z "$yes" ]; then
  echo "dry run (add --yes to reset). Seed tenants in $PGDATABASE:"
  $psql -tAc "select tenant_id || ' ' || email from app_user where email like '%@seed.example' order by 1"
  exit 0
fi
$psql -v ON_ERROR_STOP=1 -f "$here/reset-seed-tenants.sql"
if [ -n "$api" ]; then node "$here/../../scripts/dev/seed-staging.mjs" --api "$api"; fi
