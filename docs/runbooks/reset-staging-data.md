# Reset synthetic staging data

Hub #139. Scripts: `infrastructure/scripts/reset-staging.sh`, `reset-seed-tenants.sql`; seeding: `scripts/dev/seed-staging.mjs`.

## What it does
Finds seed tenants (a user whose email ends in `@seed.example`), deletes their business data, suspends the tenant, and optionally seeds a fresh one. It keeps the tenant row, its users and **all audit tables**: the audit log is insert-only and hash-chained, so a reset must never delete it. A tenant with no `@seed.example` user is never touched.

## Run it
```
MENO_ENV=staging PGHOST=… PGUSER=… PGDATABASE=… PGPASSWORD=… infrastructure/scripts/reset-staging.sh            # dry run: lists seed tenants
MENO_ENV=staging … infrastructure/scripts/reset-staging.sh --yes --seed https://<staging-api>                    # reset and seed a new tenant
```
It refuses unless `MENO_ENV` is `local` or `staging` and the database name has no `prod`. Humans run it; no CI job calls it.

## Verified and not verified
Verified: `SeedResetIntegrationTest` on PostgreSQL 17 (seed tenant emptied and suspended, audit rows kept, a real tenant untouched), the wrapper's refusals.
Not verified: a run against a real staging database, a staging database with data in tables added after this was written (the script finds tables by their `tenant_id` column, so new tenant tables are included, but a table whose rows are referenced from outside tenant tables would stop it with a clear error).
