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

## Recording copies and drills on /platform/reliability (PLT-41, SEC-15)

- **Second-region copy:** after the copy to the other region, record it on Reliability → Backups and copies: the region, that it is encrypted (name the key, never the key), the date the lock (immutability) ends, that deletion protection is on, and that it was written with credentials that cannot reach the live system. The page fails each of those that is not true. Recording the same backup and region again replaces the copy.
- **Recovery window:** the operator's monitor reports the earliest restore point and how many minutes the log archive is behind (`PUT /api/v1/platform/reliability/pitr`); the check fails when the lag is over the tier's RPO.
- **Monthly timed restore drill:** restore the newest backup into a scratch database, note the start and finish times and whether the data was checked, and record it on Reliability → Restore drills. The tier's RTO at that time is kept with the drill; a drill over the RTO or older than the interval (a setting, default 31 days) shows on the Overview.
