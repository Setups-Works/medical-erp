-- Damaged stock as its own ledger (MKT-04, RET-04): goods that can't be sold but are still in the shop. They are never part of
-- stock_balance, so nothing that sells or counts saleable stock can reach them. In: an approved adjustment with the damage reason, and
-- customer returns marked not saleable. Out: a purchase return, a destruction record, thrown away, or put back on the shelf.

create table damaged_stock_movement (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    branch_id       uuid          not null references branch (id),
    batch_id        uuid          not null,
    qty_change      numeric(18,4) not null,
    kind            varchar(20)   not null,
    source_id       uuid,
    source_line_id  uuid,
    note            varchar(200),
    idempotency_key uuid,
    occurred_at     timestamptz   not null,
    created_by      uuid,
    constraint fk_damaged_movement_batch foreign key (batch_id, tenant_id, branch_id) references batch (id, tenant_id, branch_id),
    constraint ck_damaged_movement_kind check (kind in ('WRITTEN_OFF', 'CUSTOMER_RETURN', 'SUPPLIER_RETURN', 'DESTROYED', 'DESTROY_CANCELLED', 'PUT_BACK', 'THROWN_AWAY')),
    constraint ck_damaged_movement_sign check (qty_change <> 0 and (qty_change > 0) = (kind in ('WRITTEN_OFF', 'CUSTOMER_RETURN', 'DESTROY_CANCELLED'))),
    -- A move made on the screen has a reason; the others point at their document.
    constraint ck_damaged_movement_source check ((kind in ('PUT_BACK', 'THROWN_AWAY')) = (source_id is null)
        and (source_id is not null or length(btrim(coalesce(note, ''))) between 3 and 200))
);
create index ix_damaged_movement_batch on damaged_stock_movement (tenant_id, batch_id, occurred_at desc);
create unique index ux_damaged_movement_line on damaged_stock_movement (tenant_id, kind, source_line_id) where source_line_id is not null;
create unique index ux_damaged_movement_key on damaged_stock_movement (tenant_id, idempotency_key) where idempotency_key is not null;

create function damaged_stock_movement_insert_only() returns trigger language plpgsql as $$
begin
    raise exception 'damaged_stock_movement is insert-only: add a correcting movement instead' using errcode = 'check_violation';
end $$;
create trigger trg_damaged_movement_no_change before update or delete on damaged_stock_movement
    for each row execute function damaged_stock_movement_insert_only();
create trigger trg_damaged_movement_no_truncate before truncate on damaged_stock_movement
    for each statement execute function damaged_stock_movement_insert_only();

-- Derived from the ledger, written in the same transaction.
create table damaged_stock_balance (
    batch_id    uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    branch_id   uuid          not null references branch (id),
    qty         numeric(18,4) not null,
    updated_at  timestamptz   not null,
    constraint fk_damaged_balance_batch foreign key (batch_id, tenant_id, branch_id) references batch (id, tenant_id, branch_id),
    constraint ck_damaged_balance_qty check (qty >= 0)
);
create index ix_damaged_balance_tenant on damaged_stock_balance (tenant_id, branch_id);

-- What is already recorded: approved damage write-offs, posted customer returns of goods that can't be sold, live destructions.
insert into damaged_stock_movement (id, tenant_id, branch_id, batch_id, qty_change, kind, source_id, source_line_id, occurred_at, created_by)
select gen_random_uuid(), l.tenant_id, l.branch_id, l.batch_id, -l.qty_change, 'WRITTEN_OFF', a.id, l.id, a.decided_at, a.decided_by
  from stock_adjustment_line l join stock_adjustment a on a.id = l.adjustment_id and a.tenant_id = l.tenant_id
 where a.status = 'APPROVED' and a.reason_code = 'DAMAGE' and l.qty_change < 0;
insert into damaged_stock_movement (id, tenant_id, branch_id, batch_id, qty_change, kind, source_id, source_line_id, occurred_at, created_by)
select gen_random_uuid(), l.tenant_id, l.branch_id, l.batch_id, l.qty, 'CUSTOMER_RETURN', r.id, l.id, r.posted_at, r.updated_by
  from sales_return_line l join sales_return r on r.id = l.return_id and r.tenant_id = l.tenant_id
 where r.status = 'POSTED' and l.restock_state = 'NOT_SALEABLE' and l.batch_id is not null and l.qty > 0;
insert into damaged_stock_movement (id, tenant_id, branch_id, batch_id, qty_change, kind, source_id, source_line_id, occurred_at, created_by)
select gen_random_uuid(), l.tenant_id, d.branch_id, l.batch_id, -l.qty, 'DESTROYED', d.id, l.id, d.created_at, d.created_by
  from stock_destruction_line l join stock_destruction d on d.id = l.destruction_id and d.tenant_id = l.tenant_id
  join stock_adjustment a on a.id = d.adjustment_id and a.tenant_id = d.tenant_id and a.reason_code = 'DAMAGE'
 where d.status = 'POSTED';
insert into damaged_stock_balance (batch_id, tenant_id, branch_id, qty, updated_at)
select batch_id, tenant_id, branch_id, sum(qty_change), now() from damaged_stock_movement group by batch_id, tenant_id, branch_id;

alter table damaged_stock_movement enable row level security;
create policy tenant_isolation on damaged_stock_movement using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table damaged_stock_balance enable row level security;
create policy tenant_isolation on damaged_stock_balance using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- A purchase return takes all its goods either from the shelf or from damaged stock.
alter table purchase_return add column from_damaged boolean not null default false;
