-- catalog: Rack management (/inventory/racks, CAT-07). A rack / shelf / bin location of one branch. Only the locations
-- are built here: assigning a medicine to a rack needs item_branch_setting (DATA_MODEL.md), which does not exist yet,
-- so a medicine cannot be linked to a rack until that table is built.
-- The code is stored upper-case by the service ("A-01", "COLD/2"), unique per branch; a rack is never deleted, only
-- made inactive. Access uses catalog.rack.view / catalog.rack.manage (V202612032200).

-- Lets rack point at its own tenant's branch with a composite foreign key (uq_branch_tenant_id exists since the
-- number series migration).
create table rack (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    branch_id       uuid          not null,
    code            varchar(20)   not null,
    name            varchar(80)   not null,
    shelf_note      varchar(200),
    is_active       boolean       not null default true,
    created_at      timestamptz   not null,
    created_by      uuid,
    updated_at      timestamptz   not null,
    updated_by      uuid,
    version         bigint        not null default 0,
    constraint fk_rack_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    -- Letters, digits, hyphen and slash, upper-case (the service upper-cases what was typed).
    constraint ck_rack_code check (code ~ '^[A-Z0-9/-]{1,20}$'),
    constraint ck_rack_name check (length(btrim(name)) between 1 and 80 and name !~ '[[:cntrl:]]'),
    constraint ck_rack_shelf_note check (shelf_note is null
        or (length(shelf_note) between 1 and 200 and length(btrim(shelf_note)) = length(shelf_note)
            and shelf_note !~ '[[:cntrl:]]')),
    constraint uq_rack_branch_code unique (tenant_id, branch_id, code),
    constraint uq_rack_tenant_id unique (id, tenant_id)
);
create index ix_rack_tenant_branch_active on rack (tenant_id, branch_id, is_active);

alter table rack enable row level security;
create policy tenant_isolation on rack using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
