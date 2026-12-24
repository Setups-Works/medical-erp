-- Tenant health page (/admin/health, PLT-40): what the business can see about device sync lag, failed jobs, the
-- e-invoice and e-way queues, the licence and the backups. Almost everything is read from tables that already exist;
-- this migration adds the one thing no table holds yet (the last database backups) and the permission to open the page.

-- A backup is of the whole database, not of one business, so this is platform data like `plan`: no tenant_id.
-- infrastructure/backup/backup.sh writes one row when a run ends (SUCCEEDED, or FAILED if it was interrupted by an error).
-- The row id is a random UUID made by the database (the script has no UUIDv7 generator); nothing reads it by order.
-- Businesses only ever read the latest rows through /api/v1/admin/health, which returns no file names or sizes.
create table backup_run (
    id           uuid          primary key default gen_random_uuid(),
    status       varchar(10)   not null,
    started_at   timestamptz   not null,
    finished_at  timestamptz   not null,
    size_bytes   bigint,
    uploaded     boolean       not null default false,
    -- A short sentence for a failed run; never a connection string or a path.
    message      varchar(300),
    created_at   timestamptz   not null default now(),
    constraint ck_backup_run_status check (status in ('SUCCEEDED', 'FAILED')),
    constraint ck_backup_run_times check (finished_at >= started_at),
    constraint ck_backup_run_size check (size_bytes is null or size_bytes >= 0),
    constraint ck_backup_run_message check (message is null or (message = btrim(message) and length(message) between 1 and 300)),
    constraint ck_backup_run_failed check (status = 'SUCCEEDED' or size_bytes is null)
);

create index ix_backup_run_finished on backup_run (finished_at desc);
create index ix_backup_run_ok on backup_run (finished_at desc) where status = 'SUCCEEDED';

-- Row level security: every business may read the (identical) rows; only the platform or the backup job writes.
alter table backup_run enable row level security;
create policy backup_run_read on backup_run for select using (true);
create policy backup_run_write on backup_run for all using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());

-- Permissions (ADR-0014). PAGES.md: the page is for the owner and the branch manager (OW BM); the admin role keeps
-- parity with the other administration pages.
insert into permission (code, description) values
    ('tenancy.health.view', 'See the health of the business: device sync, failed jobs, queues, licence and backups');

insert into role_permission (role, permission_code) values
    ('OWNER', 'tenancy.health.view'),
    ('BRANCH_MANAGER', 'tenancy.health.view'),
    ('ADMIN', 'tenancy.health.view');
