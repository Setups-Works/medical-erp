-- reporting: Export centre (/admin/exports; RPT-11, ADM-07, SEC-11). Every export is a job with a file kept for a while, a schedule can email a report on a rhythm, and every field is
-- classed (data_class) so restricted data needs a second person's approval, every file carries a watermark and a bulk export tells the owner.

-- The five classes of data (SEC-11). Reference data, the same for every business; whether a class needs approval is its default.
create table data_class (
    code              varchar(20)  primary key,
    label             varchar(60)  not null,
    rank              smallint     not null,
    approval_required boolean      not null,
    constraint ck_data_class_code check (code ~ '^[A-Z][A-Z_]{1,19}$'),
    constraint uq_data_class_rank unique (rank)
);
insert into data_class (code, label, rank, approval_required) values
    ('PUBLIC', 'Public', 1, false),
    ('INTERNAL', 'Internal', 2, false),
    ('CONFIDENTIAL', 'Confidential', 3, false),
    ('RESTRICTED_FINANCIAL', 'Restricted: financial', 4, true),
    ('RESTRICTED_HEALTH', 'Restricted: health', 5, true);

-- The class of one column of one export source (source_code is the source's code, column_name the file's header). A column that is not listed is INTERNAL.
create table export_field_class (
    source_code varchar(40) not null,
    column_name varchar(80) not null,
    data_class  varchar(20) not null references data_class (code),
    primary key (source_code, column_name),
    constraint ck_export_field_class_source check (source_code ~ '^[a-z][a-z0-9-]{1,39}$')
);
insert into export_field_class (source_code, column_name, data_class) values
    ('sales-bills', 'Customer', 'CONFIDENTIAL'),
    ('sales-bills', 'Doctor', 'RESTRICTED_HEALTH'),
    ('sales-bills', 'Total', 'RESTRICTED_FINANCIAL'),
    ('customer-sales', 'Customer', 'CONFIDENTIAL'),
    ('customer-sales', 'Sales', 'RESTRICTED_FINANCIAL'),
    ('outstanding-customers', 'Customer', 'CONFIDENTIAL'),
    ('outstanding-customers', 'Owes us', 'RESTRICTED_FINANCIAL'),
    ('outstanding-customers', 'Overdue', 'RESTRICTED_FINANCIAL'),
    ('outstanding-suppliers', 'Supplier', 'CONFIDENTIAL'),
    ('outstanding-suppliers', 'We owe', 'RESTRICTED_FINANCIAL'),
    ('outstanding-suppliers', 'Overdue', 'RESTRICTED_FINANCIAL'),
    ('salesman-commission', 'Salesman', 'CONFIDENTIAL'),
    ('salesman-commission', 'Commission', 'RESTRICTED_FINANCIAL'),
    ('staff-performance', 'Name', 'CONFIDENTIAL'),
    ('manufacturer-sales', 'Manufacturer', 'INTERNAL'),
    ('manufacturer-sales', 'Net sales', 'CONFIDENTIAL'),
    ('items', 'Medicine', 'INTERNAL');

create table export_job (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    kind        varchar(8)    not null,
    -- The source's code; null for the full export of every source the person may see.
    source_code varchar(40),
    format      varchar(4)    not null,
    -- The filters asked for (from, to, asOf, q, branchId...): a JSON object of text values.
    filters     jsonb         not null default '{}'::jsonb,
    status      varchar(16)   not null,
    -- The highest class of the data in the file.
    data_class  varchar(20)   not null references data_class (code),
    row_count   bigint,
    file_id     uuid,
    file_name   varchar(255),
    size_bytes  bigint,
    -- A short sentence for the person: why it failed, why it was refused.
    message     varchar(300),
    -- The inbox request that decides a restricted export.
    approval_id uuid,
    -- The schedule that made this job, when one did.
    schedule_id uuid,
    -- True when the file crossed the bulk-export threshold (the owner was told).
    bulk        boolean       not null default false,
    expires_at  timestamptz,
    created_at  timestamptz   not null,
    created_by  uuid          not null,
    updated_at  timestamptz   not null,
    updated_by  uuid,
    version     bigint        not null default 0,
    constraint ck_export_job_kind check (kind in ('REPORT', 'MASTER', 'FULL')),
    constraint ck_export_job_format check (format in ('CSV', 'XLSX', 'PDF')),
    constraint ck_export_job_status check (status in ('PENDING_APPROVAL', 'APPROVED', 'READY', 'FAILED', 'REJECTED', 'CANCELLED')),
    constraint ck_export_job_source check ((kind = 'FULL') = (source_code is null)),
    constraint ck_export_job_full_format check (kind <> 'FULL' or format = 'XLSX'),
    constraint ck_export_job_filters check (jsonb_typeof(filters) = 'object'),
    constraint ck_export_job_ready check ((status = 'READY') = (file_id is not null)),
    constraint ck_export_job_counts check ((row_count is null or row_count >= 0) and (size_bytes is null or size_bytes >= 0)),
    constraint uq_export_job_tenant_id unique (id, tenant_id),
    constraint fk_export_job_file foreign key (file_id, tenant_id) references stored_file (id, tenant_id)
);
create index ix_export_job_tenant_created on export_job (tenant_id, created_at desc, id);
create index ix_export_job_tenant_user on export_job (tenant_id, created_by, created_at desc);
alter table export_job enable row level security;
create policy tenant_isolation on export_job using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

create table export_schedule (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    name        varchar(80)   not null,
    source_code varchar(40)   not null,
    format      varchar(4)    not null,
    filters     jsonb         not null default '{}'::jsonb,
    -- The period the report covers when it runs: DAY (yesterday), WEEK (the last 7 days), MONTH_TO_DATE or PREVIOUS_MONTH. Sources with no dates ignore it.
    period      varchar(14)   not null,
    frequency   varchar(8)    not null,
    -- Weekly: 1 (Monday) to 7; monthly: 1 to 28; daily: null.
    run_day     smallint,
    -- The hour of the day (0 to 23, India time) it is sent.
    run_hour    smallint      not null,
    recipients  jsonb         not null,
    active      boolean       not null default true,
    next_run_at timestamptz   not null,
    last_run_at timestamptz,
    last_status varchar(10),
    last_message varchar(300),
    created_at  timestamptz   not null,
    created_by  uuid          not null,
    updated_at  timestamptz   not null,
    updated_by  uuid,
    version     bigint        not null default 0,
    constraint ck_export_schedule_name check (length(btrim(name)) between 1 and 80),
    constraint ck_export_schedule_format check (format in ('CSV', 'XLSX', 'PDF')),
    constraint ck_export_schedule_period check (period in ('DAY', 'WEEK', 'MONTH_TO_DATE', 'PREVIOUS_MONTH')),
    constraint ck_export_schedule_frequency check (frequency in ('DAILY', 'WEEKLY', 'MONTHLY')),
    constraint ck_export_schedule_day check ((frequency = 'DAILY' and run_day is null)
        or (frequency = 'WEEKLY' and run_day between 1 and 7) or (frequency = 'MONTHLY' and run_day between 1 and 28)),
    constraint ck_export_schedule_hour check (run_hour between 0 and 23),
    constraint ck_export_schedule_recipients check (jsonb_typeof(recipients) = 'array' and jsonb_array_length(recipients) between 1 and 10),
    constraint ck_export_schedule_filters check (jsonb_typeof(filters) = 'object'),
    constraint ck_export_schedule_last check (last_status is null or last_status in ('SENT', 'FAILED', 'SKIPPED'))
);
create index ix_export_schedule_tenant on export_schedule (tenant_id, created_at desc, id);
-- The scheduler looks across tenants for what is due.
create index ix_export_schedule_due on export_schedule (next_run_at) where active;
alter table export_schedule enable row level security;
create policy tenant_isolation on export_schedule using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- Approval of a restricted export goes through the approval inbox (PLT-19).
insert into approval_type (code, label, entity_type, amount_based, sort_order) values ('EXPORT', 'Restricted data export', 'EXPORT_JOB', false, 60);

insert into permission (code, description) values
    ('reporting.export.view', 'Open the Export centre and see your own exports'),
    ('reporting.export.run', 'Run an export and download the file'),
    ('reporting.export.schedule', 'Email a report on a schedule'),
    ('reporting.export.manage', 'See and cancel everyone''s exports'),
    ('reporting.export.restricted', 'Export restricted data (health, financial) without asking for approval'),
    ('reporting.export.full', 'Export everything the person may see in one file'),
    ('reporting.export.alert', 'Be told when someone exports a very large amount of data');
insert into role_permission (role, permission_code) values
    ('OWNER', 'reporting.export.view'), ('OWNER', 'reporting.export.run'), ('OWNER', 'reporting.export.schedule'), ('OWNER', 'reporting.export.manage'),
    ('OWNER', 'reporting.export.restricted'), ('OWNER', 'reporting.export.full'), ('OWNER', 'reporting.export.alert'),
    ('BRANCH_MANAGER', 'reporting.export.view'), ('BRANCH_MANAGER', 'reporting.export.run'), ('BRANCH_MANAGER', 'reporting.export.schedule'),
    ('ACCOUNTANT', 'reporting.export.view'), ('ACCOUNTANT', 'reporting.export.run'), ('ACCOUNTANT', 'reporting.export.schedule'),
    ('AUDITOR', 'reporting.export.view'), ('AUDITOR', 'reporting.export.run');

insert into lookup_option (list_code, code, label, sort_order) values ('setting_group', 'REPORTS', 'Reports and exports', (select coalesce(max(sort_order), 0) + 1 from lookup_option where list_code = 'setting_group'));

insert into setting_definition (key, value_type, list_code, default_value, min_value, max_value, sort_order, label, help, group_code) values
    ('reporting.export_approval_enabled', 'BOOLEAN', null, 'true', null, null, (select coalesce(max(sort_order), 0) + 1 from setting_definition),
     'Ask for approval before restricted data is exported', 'Exports with health or financial data wait for a manager''s approval, unless the person may export restricted data themselves.', 'REPORTS'),
    ('reporting.export_retention_days', 'INTEGER', null, '7', '1', '90', (select coalesce(max(sort_order), 0) + 2 from setting_definition),
     'Days an export file is kept', 'After this many days the file can no longer be downloaded; run the export again.', 'REPORTS'),
    ('reporting.export_bulk_rows', 'INTEGER', null, '10000', '100', '1000000', (select coalesce(max(sort_order), 0) + 3 from setting_definition),
     'Rows that make an export a bulk export', 'An export with at least this many rows tells the owner.', 'REPORTS'),
    ('reporting.export_bulk_per_hour', 'INTEGER', null, '5', '1', '100', (select coalesce(max(sort_order), 0) + 4 from setting_definition),
     'Exports in an hour that make a bulk export', 'A person who runs this many exports within an hour tells the owner.', 'REPORTS');
