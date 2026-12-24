-- imports: Import centre (/admin/imports, ADM-06) and bulk data import (PLT-16). Every import is a job:
-- UPLOADED -> VALIDATING -> VALIDATED -> COMMITTING -> COMPLETED (or FAILED / DISCARDED). Validation (a dry run)
-- writes only these two tables; the masters are written at commit, in one transaction.
--
-- import_job.type is the handler's type code (items today; customers, suppliers... add a handler, not a table).
-- No list of types is in the database on purpose: the handlers a deployment has are the list (rule 13).
create table import_job (
    id             uuid          primary key,
    tenant_id      uuid          not null references tenant (id),
    type           varchar(30)   not null,
    status         varchar(12)   not null default 'UPLOADED',
    file_id        uuid          not null,
    original_name  varchar(255)  not null,
    total_rows     integer       not null default 0,
    valid_rows     integer       not null default 0,
    error_rows     integer       not null default 0,
    created_rows   integer       not null default 0,
    -- The job this one re-runs (same stored file, validated again, e.g. after the missing masters were added).
    rerun_of       uuid,
    started_at     timestamptz,
    finished_at    timestamptz,
    -- A short, user-safe sentence (why it failed); never row values.
    message        varchar(500),
    -- Job-level notes, e.g. ignored columns: a JSON array of strings.
    warnings       jsonb         not null default '[]'::jsonb,
    created_at     timestamptz   not null,
    created_by     uuid,
    updated_at     timestamptz   not null,
    updated_by     uuid,
    version        bigint        not null default 0,
    constraint ck_import_job_type check (type ~ '^[a-z][a-z0-9_]{1,29}$'),
    constraint ck_import_job_status check (status in
        ('UPLOADED', 'VALIDATING', 'VALIDATED', 'COMMITTING', 'COMPLETED', 'FAILED', 'DISCARDED')),
    constraint ck_import_job_name check (length(btrim(original_name)) between 1 and 255),
    constraint ck_import_job_counts check (total_rows >= 0 and valid_rows >= 0 and error_rows >= 0
        and created_rows >= 0 and valid_rows + error_rows <= total_rows and created_rows <= total_rows),
    constraint ck_import_job_finished check ((status in ('COMPLETED', 'FAILED', 'DISCARDED')) = (finished_at is not null)),
    constraint ck_import_job_warnings check (jsonb_typeof(warnings) = 'array'),
    constraint uq_import_job_tenant_id unique (id, tenant_id),
    constraint fk_import_job_file foreign key (file_id, tenant_id) references stored_file (id, tenant_id),
    constraint fk_import_job_rerun foreign key (rerun_of, tenant_id) references import_job (id, tenant_id)
);
create index ix_import_job_tenant_created on import_job (tenant_id, created_at desc, id);
create index ix_import_job_tenant_type_status on import_job (tenant_id, type, status);
-- The stale-job sweeper looks across tenants at jobs still in flight.
create index ix_import_job_in_flight on import_job (updated_at) where status in ('UPLOADED', 'VALIDATING', 'COMMITTING');

alter table import_job enable row level security;
create policy tenant_isolation on import_job using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- One row of the uploaded file. row_number is the line of the file (the header is row 1, so the first data row is 2,
-- the number the person sees in Excel).
create table import_row (
    id             uuid          primary key,
    tenant_id      uuid          not null references tenant (id),
    job_id         uuid          not null,
    row_number     integer       not null,
    status         varchar(8)    not null,
    -- The cells as the file had them, keyed by column key (text, trimmed).
    raw_values     jsonb         not null,
    -- The first problem (field, code, message); every problem is in errors.
    field          varchar(60),
    error_code     varchar(60),
    error_message  varchar(1000),
    errors         jsonb         not null default '[]'::jsonb,
    -- The master row this line created (set when status = CREATED).
    entity_id      uuid,
    created_at     timestamptz   not null,
    created_by     uuid,
    updated_at     timestamptz   not null,
    updated_by     uuid,
    version        bigint        not null default 0,
    constraint ck_import_row_number check (row_number >= 2),
    constraint ck_import_row_status check (status in ('VALID', 'ERROR', 'CREATED')),
    constraint ck_import_row_values check (jsonb_typeof(raw_values) = 'object' and jsonb_typeof(errors) = 'array'),
    constraint ck_import_row_error check ((status = 'ERROR') = (error_code is not null and error_message is not null)),
    constraint ck_import_row_created check ((status = 'CREATED') = (entity_id is not null)),
    constraint uq_import_row_job_number unique (job_id, row_number),
    constraint fk_import_row_job foreign key (job_id, tenant_id) references import_job (id, tenant_id)
);
create index ix_import_row_tenant_job_status on import_row (tenant_id, job_id, status, row_number);

alter table import_row enable row level security;
create policy tenant_isolation on import_row using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
