-- inventory: location-level stock (MKT-06). A branch's stock can now sit in its warehouses (godown, cold room, display).
-- The ledger stays the single truth: inventory_movement gets a nullable warehouse_id (null = "not assigned to a
-- warehouse", which is where every existing and every new receipt starts), and a warehouse's stock is the sum of its
-- movements. Moving stock between two locations of the SAME branch is a document (stock_location_move) that writes two
-- ledger rows (TRANSFER_OUT and TRANSFER_IN, source LOCATION_MOVE) that cancel out, so stock_balance (per batch, per
-- branch) never changes and the nightly reconciliation still holds. Nothing is hard-coded: warehouses are the tenant's.
alter table warehouse add constraint uq_warehouse_tenant_branch_id unique (id, tenant_id, branch_id);

alter table inventory_movement add column warehouse_id uuid;
alter table inventory_movement add constraint fk_inventory_movement_warehouse
    foreign key (warehouse_id, tenant_id, branch_id) references warehouse (id, tenant_id, branch_id);
create index ix_inventory_movement_location on inventory_movement (tenant_id, branch_id, batch_id, warehouse_id);

-- One row per move, immutable: a wrong move is corrected by moving the stock back.
create table stock_location_move (
    id                 uuid          primary key,
    tenant_id          uuid          not null references tenant (id),
    branch_id          uuid          not null references branch (id),
    batch_id           uuid          not null,
    from_warehouse_id  uuid,
    to_warehouse_id    uuid,
    qty                numeric(18,4) not null,
    note               varchar(200),
    idempotency_key    varchar(64),
    request_hash       varchar(64),
    created_at         timestamptz   not null,
    created_by         uuid,
    updated_at         timestamptz   not null,
    updated_by         uuid,
    version            bigint        not null default 0,
    constraint fk_slm_batch foreign key (batch_id, tenant_id, branch_id) references batch (id, tenant_id, branch_id),
    constraint fk_slm_from foreign key (from_warehouse_id, tenant_id, branch_id)
        references warehouse (id, tenant_id, branch_id),
    constraint fk_slm_to foreign key (to_warehouse_id, tenant_id, branch_id)
        references warehouse (id, tenant_id, branch_id),
    constraint ck_slm_qty check (qty > 0 and qty < 10000000000),
    constraint ck_slm_distinct check (from_warehouse_id is distinct from to_warehouse_id),
    constraint ck_slm_note check (note is null or (length(btrim(note)) between 3 and 200 and note = btrim(note))),
    constraint ck_slm_key check ((idempotency_key is null) = (request_hash is null)
        and (idempotency_key is null or idempotency_key ~ '^[A-Za-z0-9._:-]{8,64}$'))
);
create index ix_slm_tenant_branch on stock_location_move (tenant_id, branch_id, created_at desc);
create unique index ux_slm_idempotency on stock_location_move (tenant_id, created_by, idempotency_key)
    where idempotency_key is not null;

create function stock_location_move_insert_only() returns trigger language plpgsql as $$
begin
    raise exception 'stock_location_move is insert-only: move the stock back instead' using errcode = 'check_violation';
end $$;
create trigger trg_stock_location_move_no_change before update or delete on stock_location_move
    for each row execute function stock_location_move_insert_only();

alter table stock_location_move enable row level security;
create policy tenant_isolation on stock_location_move using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- Permissions (ADR-0014). Seeing location stock uses inventory.stock.view. Moving stock between locations:
--   inventory.location.manage   OWNER, BRANCH_MANAGER, INVENTORY_MANAGER
insert into permission (code, description) values
    ('inventory.location.manage', 'Move stock between the warehouses of a branch');
insert into role_permission (role, permission_code) values
    ('OWNER', 'inventory.location.manage'),
    ('BRANCH_MANAGER', 'inventory.location.manage'),
    ('INVENTORY_MANAGER', 'inventory.location.manage');
