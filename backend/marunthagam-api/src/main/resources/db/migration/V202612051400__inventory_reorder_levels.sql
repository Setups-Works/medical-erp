-- inventory: reorder levels per medicine and branch (Low stock page /inventory/low-stock, INV-06). The DATA_MODEL.md table
-- item_branch_setting, built here with only the three quantity columns. rack_location, lead_time_days and the warehouse
-- columns are NOT built (racks cannot be assigned yet, purchase lead time and warehouses do not exist).
-- A medicine with no row here has no reorder level and never shows on the Low stock page.
-- Quantities are numeric(18,4) like the ledger; the upper bound keeps a typed value inside the column.

create table item_branch_setting (
    id            uuid          primary key,
    tenant_id     uuid          not null references tenant (id),
    branch_id     uuid          not null,
    item_id       uuid          not null,
    min_qty       numeric(18,4) not null,
    max_qty       numeric(18,4),
    reorder_qty   numeric(18,4),
    created_at    timestamptz   not null,
    created_by    uuid,
    updated_at    timestamptz   not null,
    updated_by    uuid,
    version       bigint        not null default 0,
    constraint fk_item_branch_setting_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint fk_item_branch_setting_item foreign key (item_id, tenant_id) references item (id, tenant_id),
    constraint uq_item_branch_setting unique (tenant_id, branch_id, item_id),
    constraint ck_item_branch_setting_min check (min_qty >= 0 and min_qty < 100000000000000),
    constraint ck_item_branch_setting_max check (max_qty is null or (max_qty >= min_qty and max_qty < 100000000000000)),
    constraint ck_item_branch_setting_reorder check (reorder_qty is null
        or (reorder_qty > 0 and reorder_qty < 100000000000000))
);
create index ix_item_branch_setting_tenant_item on item_branch_setting (tenant_id, item_id);

alter table item_branch_setting enable row level security;
create policy tenant_isolation on item_branch_setting using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
