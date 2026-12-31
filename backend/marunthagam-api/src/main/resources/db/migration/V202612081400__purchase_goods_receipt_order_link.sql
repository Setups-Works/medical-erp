-- Merge purchase orders (/purchase/orders/merge, PUR-19): one goods received note can receive several open orders of
-- one supplier. Each row says how much of a received line went to which order line. An order line's received quantity
-- is the sum of the rows of notes that are not cancelled, so cancelling a note makes it pending again. Still a record
-- only: no stock moves.

alter table purchase_order_line add constraint uq_purchase_order_line_tenant_id unique (id, tenant_id);
alter table goods_receipt_line add constraint uq_goods_receipt_line_tenant_id unique (id, tenant_id);

create table goods_receipt_order_alloc (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    receipt_id      uuid          not null,
    receipt_line_id uuid          not null,
    order_id        uuid          not null,
    order_line_id   uuid          not null,
    qty             numeric(14,3) not null,
    created_at      timestamptz   not null,
    created_by      uuid,
    updated_at      timestamptz   not null,
    updated_by      uuid,
    version         bigint        not null default 0,
    constraint fk_grn_alloc_receipt foreign key (receipt_id, tenant_id) references goods_receipt (id, tenant_id),
    constraint fk_grn_alloc_receipt_line foreign key (receipt_line_id, tenant_id)
        references goods_receipt_line (id, tenant_id),
    constraint fk_grn_alloc_order foreign key (order_id, tenant_id) references purchase_order (id, tenant_id),
    constraint fk_grn_alloc_order_line foreign key (order_line_id, tenant_id)
        references purchase_order_line (id, tenant_id),
    constraint ck_grn_alloc_qty check (qty > 0 and qty < 100000),
    constraint uq_grn_alloc_lines unique (receipt_line_id, order_line_id)
);
create index ix_grn_alloc_order_line on goods_receipt_order_alloc (tenant_id, order_line_id);
create index ix_grn_alloc_receipt on goods_receipt_order_alloc (tenant_id, receipt_id);

alter table goods_receipt_order_alloc enable row level security;
create policy tenant_isolation on goods_receipt_order_alloc using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
