-- inventory: the stock ledger foundation (DATA_MODEL.md "inventory"): batch, inventory_movement, stock_balance, and the
-- permission to read stock (/inventory/stock INV-10 + RPT-04, /dashboard/inventory DSH-04). Nothing posts stock yet:
-- goods receipt, sales, returns, adjustments and transfers come in later tasks and will write movements through
-- inventory.api.StockFacade in the same transaction as their document. Until then these tables are legitimately empty.
-- Money is numeric(18,4). Quantities are numeric(18,4) as well (DATA_MODEL.md gives no separate quantity scale; the
-- 3 decimals of purchase_line.qty fit inside it).
-- The rule lists in the CHECKs (movement_type, status) are the closed lists of DATA_MODEL.md, not business options.

create table batch (
    id             uuid          primary key,
    tenant_id      uuid          not null references tenant (id),
    branch_id      uuid          not null references branch (id),
    item_id        uuid          not null references item (id),
    batch_no       varchar(40)   not null,
    mfg_date       date,
    -- Last day of the expiry month (CALCULATIONS.md section 18).
    expiry_date    date          not null,
    mrp            numeric(18,4) not null,
    ptr            numeric(18,4),
    purchase_rate  numeric(18,4),
    -- Cost per base unit including free goods (CALCULATIONS.md section 9); null until a purchase set it.
    landed_cost    numeric(18,4),
    status         varchar(10)   not null default 'ACTIVE',
    created_at     timestamptz   not null,
    created_by     uuid,
    updated_at     timestamptz   not null,
    updated_by     uuid,
    version        bigint        not null default 0,
    constraint ck_batch_no check (length(btrim(batch_no)) between 1 and 40),
    constraint ck_batch_status check (status in ('ACTIVE', 'BLOCKED', 'RECALLED')),
    constraint ck_batch_dates check (mfg_date is null or expiry_date >= mfg_date),
    constraint ck_batch_prices check (mrp >= 0 and mrp < 10000000000
        and (ptr is null or (ptr >= 0 and ptr < 10000000000))
        and (purchase_rate is null or (purchase_rate >= 0 and purchase_rate < 10000000000))
        and (landed_cost is null or (landed_cost >= 0 and landed_cost < 10000000000))),
    constraint uq_batch_tenant_id unique (id, tenant_id, branch_id),
    constraint uq_batch_identity unique (tenant_id, branch_id, item_id, batch_no, expiry_date, mrp)
);
create index ix_batch_tenant_item on batch (tenant_id, item_id);
create index ix_batch_tenant_branch_expiry on batch (tenant_id, branch_id, expiry_date);

-- Insert-only ledger: a correction is a new movement, never an edit.
create table inventory_movement (
    id             uuid          primary key,
    tenant_id      uuid          not null references tenant (id),
    branch_id      uuid          not null references branch (id),
    batch_id       uuid          not null,
    qty_change     numeric(18,4) not null,
    movement_type  varchar(20)   not null,
    source_type    varchar(30),
    source_id      uuid,
    source_line_id uuid,
    occurred_at    timestamptz   not null,
    created_at     timestamptz   not null,
    created_by     uuid,
    constraint fk_inventory_movement_batch foreign key (batch_id, tenant_id, branch_id)
        references batch (id, tenant_id, branch_id),
    constraint ck_inventory_movement_qty check (qty_change <> 0),
    constraint ck_inventory_movement_type check (movement_type in ('PURCHASE', 'SALE', 'SALES_RETURN',
        'PURCHASE_RETURN', 'EXPIRY_RETURN', 'TRANSFER_OUT', 'TRANSFER_IN', 'ADJUSTMENT', 'OPENING', 'COUNT')),
    constraint ck_inventory_movement_source check ((source_type is null) = (source_id is null)
        and (source_type is null or length(btrim(source_type)) between 1 and 30))
);
create index ix_inventory_movement_batch on inventory_movement (tenant_id, batch_id, occurred_at desc);
create index ix_inventory_movement_branch on inventory_movement (tenant_id, branch_id, occurred_at desc);
create index ix_inventory_movement_source on inventory_movement (tenant_id, source_type, source_id);

create function inventory_movement_insert_only() returns trigger language plpgsql as $$
begin
    raise exception 'inventory_movement is insert-only: add a correcting movement instead' using errcode = 'check_violation';
end $$;
create trigger trg_inventory_movement_no_change before update or delete on inventory_movement
    for each row execute function inventory_movement_insert_only();
create trigger trg_inventory_movement_no_truncate before truncate on inventory_movement
    for each statement execute function inventory_movement_insert_only();

-- Derived cache of the ledger, one row per batch, written in the same transaction as the movement.
create table stock_balance (
    batch_id    uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    branch_id   uuid          not null references branch (id),
    qty         numeric(18,4) not null default 0,
    created_at  timestamptz   not null,
    created_by  uuid,
    updated_at  timestamptz   not null,
    updated_by  uuid,
    version     bigint        not null default 0,
    constraint fk_stock_balance_batch foreign key (batch_id, tenant_id, branch_id)
        references batch (id, tenant_id, branch_id),
    constraint ck_stock_balance_qty check (qty >= 0)
);
create index ix_stock_balance_tenant_branch on stock_balance (tenant_id, branch_id);

alter table batch enable row level security;
create policy tenant_isolation on batch using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table inventory_movement enable row level security;
create policy tenant_isolation on inventory_movement using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table stock_balance enable row level security;
create policy tenant_isolation on stock_balance using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- ---------- permission (seed) ----------
-- Stock overview is for OW BM IM and the pharmacist (counter staff look up stock and batches).
insert into permission_module (code, label, sort_order) values ('inventory', 'Inventory', 8);
insert into permission (code, description) values
    ('inventory.stock.view', 'See stock, batches, expiry and stock value');
insert into role_permission (role, permission_code) values
    ('OWNER', 'inventory.stock.view'),
    ('BRANCH_MANAGER', 'inventory.stock.view'),
    ('INVENTORY_MANAGER', 'inventory.stock.view'),
    ('PHARMACIST', 'inventory.stock.view');
