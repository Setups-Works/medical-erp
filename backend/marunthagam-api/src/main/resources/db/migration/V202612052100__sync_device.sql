-- sync: device registration (AUT-11, ONBOARDING.md step 11). A device is one computer or counter that bills for a branch;
-- the offline sync protocol (P5) will hang batches and cursors off it, so the id is a UUIDv7 made here.
-- Table shape follows DATA_MODEL.md `device(id, tenant_id, branch_id, name, status, registered_by, last_sync_at)`.
--
-- Rules marked "mine" are this task's own choices; Prakalya (BA) to confirm:
--   * a device name is 1-60 characters, no spaces at the ends, no control characters;
--   * two ACTIVE devices of one branch can't share a name (case-insensitive); a retired device frees its name;
--   * a device is retired, never deleted (offline documents may still carry its id).
-- Not here (no rule in the docs yet): the plan's device limit (needs the subscription plan catalogue, PLT-14), counters
-- and printer profiles per counter (desktop shell, P4).

create table device (
    id             uuid         primary key,
    tenant_id      uuid         not null references tenant (id),
    branch_id      uuid         not null,
    name           varchar(60)  not null,
    status         varchar(10)  not null default 'ACTIVE',
    registered_by  uuid,
    last_sync_at   timestamptz,
    created_at     timestamptz  not null,
    created_by     uuid,
    updated_at     timestamptz  not null,
    updated_by     uuid,
    version        bigint       not null default 0,
    constraint ck_device_name check (char_length(name) between 1 and 60 and name = btrim(name)
                                     and name !~ '[[:cntrl:]]'),
    constraint ck_device_status check (status in ('ACTIVE', 'RETIRED')),
    -- A device can only point at its own tenant's branch.
    constraint fk_device_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id)
);

create unique index ux_device_active_name on device (tenant_id, branch_id, lower(name)) where status = 'ACTIVE';
create index ix_device_tenant_branch on device (tenant_id, branch_id, status);

alter table device enable row level security;
create policy tenant_isolation on device using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- The step is built now; it stays optional (ONBOARDING.md rule 2).
update onboarding_step set available = true where code = 'DEVICES';

-- Permissions (ADR-0014). PAGES.md: the page is for the owner and branch manager (OW BM).
insert into permission_module (code, label, sort_order)
    select 'sync', 'Devices and sync', coalesce(max(sort_order), 0) + 1 from permission_module;

insert into permission (code, description) values
    ('sync.device.view', 'See the registered devices'),
    ('sync.device.manage', 'Register, rename and retire devices');

insert into role_permission (role, permission_code) values
    ('OWNER', 'sync.device.view'),
    ('OWNER', 'sync.device.manage'),
    ('BRANCH_MANAGER', 'sync.device.view'),
    ('BRANCH_MANAGER', 'sync.device.manage'),
    ('ADMIN', 'sync.device.view'),
    ('ADMIN', 'sync.device.manage');
