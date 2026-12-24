-- sync: printer profiles and counters (DSK-03 "printer profiles per counter", AUT-11, ONBOARDING.md steps 6 and 11).
-- A printer profile is how a branch prints a bill (paper, copies, auto cut). A counter is a billing point of a branch
-- with an optional default printer profile; a device (computer) is assigned to one counter. Additive: V202612052100
-- (device) is not edited, device only gets one new nullable column.
--
-- Rules marked "mine" are this task's own choices; Prakalya (BA) to confirm:
--   * profile and counter names are 1-60 characters, trimmed, no control characters;
--   * two ACTIVE profiles (or two ACTIVE counters) of one branch can't share a name (case-insensitive);
--   * paper size comes from the platform list lookup_option 'paper_size' (no new list; the list already existed);
--   * copies 1..20 is the hard ceiling in the database; the limit offered to users is configuration
--     (meno.sync.printer-max-copies, default 5) and is sent to the screen by /api/v1/sync/devices/options;
--   * nothing is deleted: profiles and counters are made inactive;
--   * a profile used by an ACTIVE counter, and a counter with an ACTIVE device, can't be made inactive (service rule);
--   * a counter and its profile, and a device and its counter, belong to the same branch (composite foreign keys
--     below); retiring a device clears its counter link (service rule).

create table printer_profile (
    id              uuid         primary key,
    tenant_id       uuid         not null references tenant (id),
    branch_id       uuid         not null,
    name            varchar(60)  not null,
    -- The list code is a column so the foreign key can point at lookup_option (list_code, code), as catalog units do.
    paper_size_list varchar(50)  not null default 'paper_size',
    paper_size      varchar(50)  not null,
    copies          smallint     not null default 1,
    auto_cut        boolean      not null default false,
    active          boolean      not null default true,
    created_at      timestamptz  not null,
    created_by      uuid,
    updated_at      timestamptz  not null,
    updated_by      uuid,
    version         bigint       not null default 0,
    constraint ck_printer_profile_name check (char_length(name) between 1 and 60 and name = btrim(name)
                                              and name !~ '[[:cntrl:]]'),
    constraint ck_printer_profile_copies check (copies between 1 and 20),
    constraint ck_printer_profile_list check (paper_size_list = 'paper_size'),
    constraint fk_printer_profile_paper foreign key (paper_size_list, paper_size)
        references lookup_option (list_code, code),
    constraint fk_printer_profile_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    -- Targets of the composite foreign keys that keep a counter in the same tenant and branch as its profile.
    constraint uq_printer_profile_scope unique (id, branch_id, tenant_id)
);

create unique index ux_printer_profile_active_name on printer_profile (tenant_id, branch_id, lower(name))
    where active;
create index ix_printer_profile_tenant_branch on printer_profile (tenant_id, branch_id, active);

create table counter (
    id                 uuid         primary key,
    tenant_id          uuid         not null references tenant (id),
    branch_id          uuid         not null,
    name               varchar(60)  not null,
    printer_profile_id uuid,
    has_cash_drawer    boolean      not null default false,
    active             boolean      not null default true,
    created_at         timestamptz  not null,
    created_by         uuid,
    updated_at         timestamptz  not null,
    updated_by         uuid,
    version            bigint       not null default 0,
    constraint ck_counter_name check (char_length(name) between 1 and 60 and name = btrim(name)
                                      and name !~ '[[:cntrl:]]'),
    constraint fk_counter_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    -- A null printer_profile_id skips this key; otherwise the profile must be of the same tenant AND branch.
    constraint fk_counter_printer_profile foreign key (printer_profile_id, branch_id, tenant_id)
        references printer_profile (id, branch_id, tenant_id),
    constraint uq_counter_scope unique (id, branch_id, tenant_id)
);

create unique index ux_counter_active_name on counter (tenant_id, branch_id, lower(name)) where active;
create index ix_counter_tenant_branch on counter (tenant_id, branch_id, active);
create index ix_counter_printer_profile on counter (tenant_id, printer_profile_id);

alter table printer_profile enable row level security;
create policy tenant_isolation on printer_profile using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

alter table counter enable row level security;
create policy tenant_isolation on counter using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- The counter a device bills at (null = not assigned). Same tenant and branch, enforced by the key.
alter table device add column counter_id uuid;
alter table device add constraint fk_device_counter foreign key (counter_id, branch_id, tenant_id)
    references counter (id, branch_id, tenant_id);
create index ix_device_counter on device (tenant_id, counter_id) where counter_id is not null;
