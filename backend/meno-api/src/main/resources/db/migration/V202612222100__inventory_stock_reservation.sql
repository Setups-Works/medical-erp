-- inventory: stock reservation (INV-17, /inventory/reservations). A claim on the stock of a medicine at a branch for a confirmed
-- order, a held bill, or a manual hold: available = on hand - reserved. Sales calls the inventory API to reserve when an order is
-- confirmed or a bill is held and to release when it is cancelled or discarded (the source owns its own audit); a person can also
-- reserve by hand. A reservation never moves stock (no ledger row): it only lowers what is offered as available. Builder's rules
-- (RESEARCHED_ANSWERS.md, confidence C): by medicine, not batch; reservations from orders and held bills are recorded even when they
-- exceed what is available (the page flags it), a manual one is refused beyond what is available; a manual one may carry an expiry date.
create table stock_reservation (
    id            uuid          primary key,
    tenant_id     uuid          not null references tenant (id),
    branch_id     uuid          not null references branch (id),
    item_id       uuid          not null,
    qty           numeric(18,4) not null,
    source_type   varchar(12)   not null,
    source_id     uuid,
    reference     varchar(200),
    status        varchar(10)   not null default 'ACTIVE',
    expires_on    date,
    released_at   timestamptz,
    released_by   uuid,
    release_reason varchar(200),
    idempotency_key uuid,
    created_at    timestamptz   not null,
    created_by    uuid,
    updated_at    timestamptz   not null,
    updated_by    uuid,
    version       bigint        not null default 0,
    constraint fk_stock_reservation_item foreign key (item_id, tenant_id) references item (id, tenant_id),
    constraint ck_stock_reservation_qty check (qty > 0 and qty < 100000000),
    constraint ck_stock_reservation_source check (source_type in ('HELD_BILL', 'SALES_ORDER', 'MANUAL') and ((source_type = 'MANUAL') = (source_id is null))),
    constraint ck_stock_reservation_status check (status in ('ACTIVE', 'RELEASED')),
    constraint ck_stock_reservation_reference check (reference is null or (reference = btrim(reference) and char_length(reference) between 1 and 200 and reference !~ '[[:cntrl:]]')),
    constraint ck_stock_reservation_released check ((status = 'RELEASED') = (released_at is not null)),
    constraint ck_stock_reservation_reason check (release_reason is null or (release_reason = btrim(release_reason) and char_length(release_reason) between 3 and 200 and release_reason !~ '[[:cntrl:]]'))
);
-- One active claim per source and medicine; a re-reserve replaces it.
create unique index ux_stock_reservation_source on stock_reservation (tenant_id, source_type, source_id, item_id) where status = 'ACTIVE' and source_id is not null;
create unique index ux_stock_reservation_idem on stock_reservation (tenant_id, idempotency_key) where idempotency_key is not null;
create index ix_stock_reservation_item on stock_reservation (tenant_id, branch_id, item_id) where status = 'ACTIVE';
create index ix_stock_reservation_list on stock_reservation (tenant_id, status, created_at desc);

alter table stock_reservation enable row level security;
create policy tenant_isolation on stock_reservation using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('inventory.reservation.view', 'See reserved stock and what is available'),
    ('inventory.reservation.manage', 'Reserve stock by hand and release a manual reservation');
insert into role_permission (role, permission_code)
select r.role, p.code from (values ('OWNER'), ('BRANCH_MANAGER'), ('INVENTORY_MANAGER')) as r(role),
       (values ('inventory.reservation.view'), ('inventory.reservation.manage')) as p(code);
