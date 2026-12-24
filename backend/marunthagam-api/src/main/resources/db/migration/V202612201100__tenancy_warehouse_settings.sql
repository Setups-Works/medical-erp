-- tenancy: Warehouse settings (MKT-06, /admin/warehouses): the warehouse a branch usually receives stock into and
-- issues stock from. One row per branch, created when the owner first sets a default; a branch with no row has no
-- default. Both warehouses must belong to the same branch (composite FK). Only the settings are stored here: purchase
-- receipts and billing read them through tenancy.api.WarehouseDirectory when they start choosing a warehouse.
create table branch_warehouse_setting (
    id                        uuid         primary key,
    tenant_id                 uuid         not null references tenant (id),
    branch_id                 uuid         not null,
    default_in_warehouse_id   uuid,
    default_out_warehouse_id  uuid,
    created_at                timestamptz  not null,
    created_by                uuid,
    updated_at                timestamptz  not null,
    updated_by                uuid,
    version                   bigint       not null default 0,
    constraint uq_branch_warehouse_setting_branch unique (tenant_id, branch_id),
    constraint fk_branch_warehouse_setting_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint fk_branch_warehouse_setting_in foreign key (default_in_warehouse_id, tenant_id, branch_id)
        references warehouse (id, tenant_id, branch_id),
    constraint fk_branch_warehouse_setting_out foreign key (default_out_warehouse_id, tenant_id, branch_id)
        references warehouse (id, tenant_id, branch_id)
);
create index ix_branch_warehouse_setting_in on branch_warehouse_setting (tenant_id, default_in_warehouse_id)
    where default_in_warehouse_id is not null;
create index ix_branch_warehouse_setting_out on branch_warehouse_setting (tenant_id, default_out_warehouse_id)
    where default_out_warehouse_id is not null;

alter table branch_warehouse_setting enable row level security;
create policy tenant_isolation on branch_warehouse_setting using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- Permission (ADR-0014). PAGES.md: Warehouse settings is for OW BM. Reading the page needs it too.
insert into permission (code, description) values
    ('tenancy.warehousesetting.manage', 'Set the default receiving and issuing warehouse of a branch');
insert into role_permission (role, permission_code) values
    ('OWNER', 'tenancy.warehousesetting.manage'),
    ('BRANCH_MANAGER', 'tenancy.warehousesetting.manage');
