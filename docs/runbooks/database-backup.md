# Database backup and restore

Hub #138 and #374. Scripts: `infrastructure/backup/`. Retention: 7 daily, 4 weekly (Sundays), 3 monthly (the 1st).

## What runs
`backup.sh` writes a custom-format `pg_dump` (`meno-<db>-<UTC time>.dump` plus `.sha256`), uploads both to the Azure Blob container when `AZURE_STORAGE_ACCOUNT` and `AZURE_STORAGE_CONTAINER` are set (managed identity, `--auth-mode login`), then `retention.py` removes local files outside the policy. Cron: `meno-backup.cron`. Config values live in `/etc/meno/backup.env` on the VM, never in git.

## Restore (also the monthly test)
```
restore.sh /path/meno-<db>-<time>.dump <target-database>
```
It checks the sha256, creates the database if missing, restores with `--clean --if-exists`, and prints the table count. A target containing `prod` needs `--force`. **Test a restore into a scratch database once a month and note it here.**

## Blob retention
Retention in the container is applied the same way: list blob names, pipe them to `retention.py --names`, delete what it prints (`az storage blob delete`). Not automated yet; add it to the cron line once the storage account exists.

## Verified and not verified
**Health page (PLT-40).** When a run ends, `backup.sh` inserts one row into `backup_run` (status SUCCEEDED or FAILED, start and finish time, size, whether it was uploaded) with `psql`, using the same `PG*` variables as the dump; the tenant health page (`/admin/health`) reads the newest rows and shows the age of the last good backup (amber after 36 hours, red after 72, or red when the newest run failed; `meno.platform.health.backup-*-hours`). The role in `PGUSER` must be allowed to write `backup_run` (the table owner, or a role with the RLS bypass); set `RECORD_RUN=0` to skip recording. A recording failure prints a warning and never fails the backup.

Verified: dump and restore round trip on PostgreSQL 17 (500 rows, identical sums), checksum, the production-name guard, retention logic (`infrastructure/backup/test_retention.py`).
Not verified: the Azure upload and blob retention (no storage account was touched), the cron install, and restore time on a real-size database.
