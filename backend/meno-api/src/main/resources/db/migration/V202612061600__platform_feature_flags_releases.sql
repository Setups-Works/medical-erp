-- platform: feature flags, release channels and staged desktop rollout (PLT-39, /platform/releases).
--
-- Flag definitions, channels, stages and desktop releases are the same for every tenant (MENO staff manage them).
-- Per-tenant rows (an override, a tenant's channel) carry tenant_id and RLS. A tenant request may read its own rows
-- and the shared tables; only the platform realm writes. Builder's rules, Prakalya to confirm: a flag is on for a
-- tenant when an override says so, else when `enabled`, else when the tenant is on the early-access channel and
-- `early_access_enabled`. Rollout stages (5 / 25 / 100 %) are rows, not code (ENTERPRISE_READINESS.md section 6).

create table release_channel (
    code        varchar(20) primary key,
    label       varchar(60) not null,
    sort_order  int         not null unique
);
insert into release_channel (code, label, sort_order) values
    ('STABLE', 'Stable', 10),
    ('EARLY_ACCESS', 'Early access', 20);

create table rollout_stage (
    percent     int primary key,
    sort_order  int not null unique,
    constraint ck_rollout_stage_percent check (percent between 1 and 100)
);
insert into rollout_stage (percent, sort_order) values (5, 10), (25, 20), (100, 30);

create table feature_flag (
    code                  varchar(60)  primary key,
    name                  varchar(120) not null,
    description           varchar(300) not null default '',
    enabled               boolean      not null default false,
    early_access_enabled  boolean      not null default false,
    created_at            timestamptz  not null,
    created_by            uuid,
    updated_at            timestamptz  not null,
    updated_by            uuid,
    version               bigint       not null default 1,
    constraint ck_feature_flag_code check (code ~ '^[a-z][a-z0-9_.-]{2,59}$'),
    constraint ck_feature_flag_name check (length(trim(name)) > 0)
);

create table feature_flag_tenant (
    flag_code   varchar(60) not null references feature_flag (code),
    tenant_id   uuid        not null references tenant (id),
    enabled     boolean     not null,
    set_by      uuid,
    set_at      timestamptz not null,
    primary key (flag_code, tenant_id)
);
create index ix_feature_flag_tenant_tenant on feature_flag_tenant (tenant_id);

create table tenant_release_channel (
    tenant_id   uuid        primary key references tenant (id),
    channel     varchar(20) not null references release_channel (code),
    set_by      uuid,
    set_at      timestamptz not null
);

create table desktop_release (
    id               uuid        primary key,
    app_version      varchar(30) not null,
    channel          varchar(20) not null references release_channel (code),
    notes            varchar(500) not null default '',
    status           varchar(12) not null default 'DRAFT',
    rollout_percent  int         not null default 0,
    halt_reason      varchar(200),
    created_at       timestamptz not null,
    created_by       uuid,
    updated_at       timestamptz not null,
    updated_by       uuid,
    version          bigint      not null default 1,
    constraint uq_desktop_release unique (app_version, channel),
    constraint ck_desktop_release_version check (app_version ~ '^[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.]+)?$'),
    constraint ck_desktop_release_status check (status in ('DRAFT', 'ROLLING_OUT', 'HALTED', 'COMPLETE')),
    constraint ck_desktop_release_percent check (rollout_percent between 0 and 100),
    constraint ck_desktop_release_draft check ((status = 'DRAFT') = (rollout_percent = 0)),
    constraint ck_desktop_release_complete check ((status = 'COMPLETE') = (rollout_percent = 100)),
    constraint ck_desktop_release_halt check (status <> 'HALTED' or halt_reason is not null)
);

-- Every platform write, newest first on the page. Not a tenant audit: staff are not tenant users.
create table platform_change (
    id          uuid         primary key,
    at          timestamptz  not null,
    staff_id    uuid         not null references platform_user (id),
    action      varchar(40)  not null,
    subject     varchar(120) not null,
    summary     varchar(300) not null
);
create index ix_platform_change_at on platform_change (at desc, id desc);

-- Shared tables: everybody reads, only the platform realm writes.
alter table release_channel enable row level security;
create policy read_all on release_channel for select using (true);
create policy platform_write on release_channel for all using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
alter table rollout_stage enable row level security;
create policy read_all on rollout_stage for select using (true);
create policy platform_write on rollout_stage for all using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
alter table feature_flag enable row level security;
create policy read_all on feature_flag for select using (true);
create policy platform_write on feature_flag for all using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
alter table desktop_release enable row level security;
create policy read_all on desktop_release for select using (true);
create policy platform_write on desktop_release for all using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());

-- Per-tenant rows: the tenant reads its own, the platform realm reads and writes all.
alter table feature_flag_tenant enable row level security;
create policy tenant_read on feature_flag_tenant for select using (tenant_id = app_current_tenant());
create policy platform_all on feature_flag_tenant for all using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
alter table tenant_release_channel enable row level security;
create policy tenant_read on tenant_release_channel for select using (tenant_id = app_current_tenant());
create policy platform_all on tenant_release_channel for all using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());

alter table platform_change enable row level security;
create policy platform_only on platform_change using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());

-- Staff permissions. The existing staff who may load reference data keep full access, so they get both.
insert into platform_permission (code, label, sort_order) values
    ('platform.release.view',   'See feature flags, channels and desktop releases', 30),
    ('platform.release.manage', 'Change flags, channels and desktop rollouts',        40);
insert into platform_user_permission (user_id, permission_code)
    select user_id, p.code from platform_user_permission
    cross join (values ('platform.release.view'), ('platform.release.manage')) as p (code)
    where permission_code = 'platform.reference.manage';

-- The console picks a tenant by name or code, so the platform realm may read the tenant row (read only; the page
-- selects id, name and code and nothing else). Every other tenant table stays closed to staff (ADR-0020).
create policy platform_read on tenant for select using (app_platform());
