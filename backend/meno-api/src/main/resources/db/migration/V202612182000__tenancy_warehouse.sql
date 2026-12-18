-- tenancy: Warehouses (godowns, cold rooms) of a branch, and a medicine's default in / out warehouse (CAT-27, MKT-06).
-- Only the list is built here: location-level stock and transfers between warehouses come later, so the stock ledger
-- tables are NOT changed. No rows are seeded: every business adds its own. A warehouse is never deleted, only made
-- inactive. ⚠ Limits are the builder's choice, Prakalya to confirm.
create table warehouse (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    branch_id   uuid          not null,
    code        varchar(30)   not null,
    name        varchar(100)  not null,
    cold_room   boolean       not null default false,
    is_active   boolean       not null default true,
    created_at  timestamptz   not null,
    created_by  uuid,
    updated_at  timestamptz   not null,
    updated_by  uuid,
    version     bigint        not null default 0,
    constraint ck_warehouse_code check (code ~ '^[A-Z0-9/_-]{1,30}$'),
    constraint ck_warehouse_name check (length(name) between 1 and 100 and name = btrim(name)
        and name !~ '[[:cntrl:]]' and name !~ '\s{2,}'),
    constraint fk_warehouse_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint uq_warehouse_branch_code unique (tenant_id, branch_id, code),
    constraint uq_warehouse_tenant_id unique (id, tenant_id)
);
create unique index ux_warehouse_branch_name on warehouse (tenant_id, branch_id, lower(name));
create index ix_warehouse_tenant_branch on warehouse (tenant_id, branch_id, is_active);

alter table warehouse enable row level security;
create policy tenant_isolation on warehouse using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- A medicine's usual receiving and issuing warehouse (CAT-27). Stored only: purchase and billing do not apply them yet.
alter table item
    add column default_in_warehouse_id  uuid,
    add column default_out_warehouse_id uuid,
    add constraint fk_item_default_in_warehouse foreign key (default_in_warehouse_id, tenant_id)
        references warehouse (id, tenant_id),
    add constraint fk_item_default_out_warehouse foreign key (default_out_warehouse_id, tenant_id)
        references warehouse (id, tenant_id);
create index ix_item_default_in_warehouse on item (tenant_id, default_in_warehouse_id)
    where default_in_warehouse_id is not null;
create index ix_item_default_out_warehouse on item (tenant_id, default_out_warehouse_id)
    where default_out_warehouse_id is not null;

-- Permissions (ADR-0014). PAGES.md: Warehouse management is for OW BM IM.
--   tenancy.warehouse.view    see the warehouses        OWNER, BRANCH_MANAGER, INVENTORY_MANAGER
--   tenancy.warehouse.manage  add, change, deactivate   OWNER, BRANCH_MANAGER, INVENTORY_MANAGER
insert into permission (code, description) values
    ('tenancy.warehouse.view', 'See the warehouses of a branch'),
    ('tenancy.warehouse.manage', 'Add, change and deactivate warehouses');

insert into role_permission (role, permission_code) values
    ('OWNER', 'tenancy.warehouse.view'),
    ('BRANCH_MANAGER', 'tenancy.warehouse.view'),
    ('INVENTORY_MANAGER', 'tenancy.warehouse.view'),
    ('OWNER', 'tenancy.warehouse.manage'),
    ('BRANCH_MANAGER', 'tenancy.warehouse.manage'),
    ('INVENTORY_MANAGER', 'tenancy.warehouse.manage');
