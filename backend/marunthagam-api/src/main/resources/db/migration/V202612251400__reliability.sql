-- Reliability (/platform/reliability): high availability and disaster recovery (PLT-41), performance budgets (PLT-43) and
-- ransomware-resistant backups (SEC-15). Platform data (no tenant): one set for the whole service, staff realm only.

-- The service tiers with their recovery targets (ENTERPRISE_READINESS.md section 1).
create table dr_tier (
    code             varchar(20)   primary key,
    label            varchar(60)   not null,
    availability_pct numeric(5,3)  not null,
    rpo_minutes      integer       not null,
    rto_minutes      integer       not null,
    sort_order       integer       not null default 0,
    constraint ck_dr_tier_code check (code ~ '^[A-Z][A-Z_]{1,19}$'),
    constraint ck_dr_tier_availability check (availability_pct between 90 and 100),
    constraint ck_dr_tier_rpo check (rpo_minutes between 1 and 10080),
    constraint ck_dr_tier_rto check (rto_minutes between 1 and 10080)
);
insert into dr_tier (code, label, availability_pct, rpo_minutes, rto_minutes, sort_order) values
    ('PILOT', 'Pilot', 99.000, 15, 240, 10),
    ('STANDARD', 'Standard', 99.500, 15, 120, 20),
    ('ENTERPRISE', 'Enterprise', 99.900, 5, 60, 30);

-- How this service is run: its tier and the recovery settings the checks hold it to.
create table reliability_setting (
    code        varchar(40)  primary key,
    label       varchar(140) not null,
    int_value   integer,
    text_value  varchar(60),
    unit        varchar(20)  not null,
    updated_at  timestamptz  not null default now(),
    updated_by  uuid,
    version     bigint       not null default 1,
    constraint ck_reliability_setting_code check (code ~ '^[a-z][a-z0-9_]{2,39}$'),
    constraint ck_reliability_setting_one check ((int_value is null) <> (text_value is null)),
    constraint ck_reliability_setting_range check (int_value is null or int_value between 0 and 3650),
    constraint ck_reliability_setting_flag check (unit <> 'on/off' or int_value in (0, 1))
);
insert into reliability_setting (code, label, int_value, text_value, unit) values
    ('active_tier',         'The tier this service is run at',                          null, 'PILOT', 'tier'),
    ('primary_region',      'Region of the database (a provider region id, e.g. centralindia)', null, '', 'region'),
    ('pitr_enabled',        'Point-in-time recovery is switched on at the database',    0,    null, 'on/off'),
    ('pitr_retention_days', 'Point-in-time recovery keeps history for',                 7,    null, 'days'),
    ('drill_interval_days', 'A timed restore drill is due every',                       31,   null, 'days'),
    ('min_lock_days',       'A backup copy must stay locked (immutable) for at least',  7,    null, 'days'),
    ('perf_stale_days',     'A performance measurement older than this is stale',       14,   null, 'days');

-- What the database says about its own recovery window, reported by the operator's monitor (the host knows, this service only records).
create table pitr_status (
    id                     smallint     primary key default 1,
    earliest_restore_point timestamptz  not null,
    archive_lag_minutes    integer      not null,
    reported_at            timestamptz  not null,
    reported_by            uuid,
    constraint ck_pitr_status_single check (id = 1),
    constraint ck_pitr_status_lag check (archive_lag_minutes between 0 and 100000)
);

-- Copies of a backup in another place (SEC-15): where, encrypted, locked until, protected from deletion, under separate credentials.
create table backup_copy (
    id                   uuid         primary key,
    backup_run_id        uuid         not null references backup_run (id),
    region               varchar(40)  not null,
    encrypted            boolean      not null,
    key_ref              varchar(80),
    immutable_until      timestamptz,
    deletion_protected   boolean      not null,
    separate_credentials boolean      not null,
    verified_at          timestamptz,
    recorded_by          uuid,
    created_at           timestamptz  not null default now(),
    constraint ck_backup_copy_region check (region ~ '^[a-z0-9-]{2,40}$'),
    constraint ck_backup_copy_key check (key_ref is null or (key_ref = btrim(key_ref) and length(key_ref) between 1 and 80)),
    constraint ck_backup_copy_key_needed check (not encrypted or key_ref is not null),
    constraint uq_backup_copy unique (backup_run_id, region)
);
create index ix_backup_copy_run on backup_copy (backup_run_id);

-- A timed restore drill into a scratch database: how long it took against the tier's RTO.
create table restore_drill (
    id                uuid         primary key,
    backup_run_id     uuid         references backup_run (id),
    started_at        timestamptz  not null,
    finished_at       timestamptz  not null,
    duration_seconds  integer      generated always as (extract(epoch from (finished_at - started_at))::integer) stored,
    passed            boolean      not null,
    rto_target_minutes integer     not null,
    note              varchar(300),
    recorded_by       uuid,
    created_at        timestamptz  not null default now(),
    constraint ck_restore_drill_times check (finished_at >= started_at),
    constraint ck_restore_drill_rto check (rto_target_minutes between 1 and 10080),
    constraint ck_restore_drill_note check (note is null or (note = btrim(note) and length(note) between 1 and 300))
);
create index ix_restore_drill_finished on restore_drill (finished_at desc);

-- Performance budgets (the numbers equal contracts/performance/budgets.json, which CI reads; a test keeps them equal) and what was measured.
create table perf_budget (
    code         varchar(30)  primary key,
    label        varchar(120) not null,
    percentile   smallint,
    threshold_ms integer      not null,
    measured_on  varchar(100) not null,
    sort_order   integer      not null default 0,
    constraint ck_perf_budget_code check (code ~ '^[A-Z][A-Z_]{1,29}$'),
    constraint ck_perf_budget_percentile check (percentile is null or percentile between 50 and 99),
    constraint ck_perf_budget_threshold check (threshold_ms between 1 and 600000)
);
insert into perf_budget (code, label, percentile, threshold_ms, measured_on, sort_order) values
    ('POS_KEYSTROKE', 'POS keystroke to screen', null, 50, 'Counter PC with 4 GB RAM, desktop app', 10),
    ('ITEM_SEARCH', 'Item search (name, salt or barcode)', 95, 150, 'API, 50k items per business', 20),
    ('BILL_SAVE', 'Save a POS bill (online, server side)', 95, 500, 'API', 30),
    ('PAGE_LOAD', 'Page first load', null, 2000, '4 GB PC, 10 Mbps', 40);
create table perf_measurement (
    id          uuid          primary key,
    budget_code varchar(30)   not null references perf_budget (code),
    value_ms    numeric(10,2) not null,
    build_ref   varchar(60),
    source      varchar(10)   not null,
    measured_at timestamptz   not null,
    recorded_by uuid,
    created_at  timestamptz   not null default now(),
    constraint ck_perf_measurement_value check (value_ms >= 0),
    constraint ck_perf_measurement_source check (source in ('CI', 'MANUAL')),
    constraint ck_perf_measurement_build check (build_ref is null or (build_ref = btrim(build_ref) and length(build_ref) between 1 and 60))
);
create index ix_perf_measurement_budget on perf_measurement (budget_code, measured_at desc);

alter table dr_tier enable row level security;
create policy platform_only on dr_tier using (app_platform() or app_rls_bypass()) with check (app_platform() or app_rls_bypass());
alter table reliability_setting enable row level security;
create policy platform_only on reliability_setting using (app_platform() or app_rls_bypass()) with check (app_platform() or app_rls_bypass());
alter table pitr_status enable row level security;
create policy platform_only on pitr_status using (app_platform() or app_rls_bypass()) with check (app_platform() or app_rls_bypass());
alter table backup_copy enable row level security;
create policy platform_only on backup_copy using (app_platform() or app_rls_bypass()) with check (app_platform() or app_rls_bypass());
alter table restore_drill enable row level security;
create policy platform_only on restore_drill using (app_platform() or app_rls_bypass()) with check (app_platform() or app_rls_bypass());
alter table perf_budget enable row level security;
create policy platform_only on perf_budget using (app_platform() or app_rls_bypass()) with check (app_platform() or app_rls_bypass());
alter table perf_measurement enable row level security;
create policy platform_only on perf_measurement using (app_platform() or app_rls_bypass()) with check (app_platform() or app_rls_bypass());

insert into platform_permission (code, label, sort_order) values
    ('platform.reliability.view',   'See backups, recovery targets, restore drills and performance budgets', 900),
    ('platform.reliability.manage', 'Change recovery settings and record backup copies, drills and measurements', 910);
insert into platform_user_permission (user_id, permission_code)
    select distinct u.user_id, p.code from platform_user_permission u
    cross join (values ('platform.reliability.view'), ('platform.reliability.manage')) as p (code)
    where u.permission_code = 'platform.privileged.manage'
    on conflict do nothing;
insert into platform_user_permission (user_id, permission_code)
    select distinct u.user_id, 'platform.reliability.view' from platform_user_permission u
    where u.permission_code = 'platform.privileged.view'
    on conflict do nothing;
