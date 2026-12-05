-- purchase: purchase orders (PUR-01, /purchase/orders and /purchase/orders/new). An order is what the pharmacy asks a
-- supplier for BEFORE goods arrive. It is NOT a tax document: no GST, no discount, no stock movement; the subtotal is
-- only quantity x expected rate, summed. Receiving against an order (PUR-13) and edit-draft are not built yet.
-- Lifecycle (closed, like purchase_invoice.status): DRAFT -> ISSUED -> CANCELLED, or DRAFT -> CANCELLED. A cancelled
-- order is never edited or deleted; nothing is ever deleted.
-- Limits below are mine (Prakalya to confirm): qty < 100000 with 3 decimals, rate < 1000000 with 4 decimals, so a
-- line amount stays under 10^11 and even 200 lines fit numeric(18,4); no item twice on one order; reason <= 200,
-- notes <= 500. The number of lines allowed (200) is configuration (meno.purchase.order.max-lines), not a constraint.

create table purchase_order (
    id               uuid          primary key,
    tenant_id        uuid          not null references tenant (id),
    branch_id        uuid          not null,
    fy_id            uuid          not null,
    doc_no           varchar(40)   not null,
    doc_date         date          not null,
    party_id         uuid          not null,
    expected_date    date,
    notes            varchar(500),
    status           varchar(10)   not null default 'DRAFT',
    subtotal         numeric(18,4) not null default 0,
    issued_at        timestamptz,
    cancelled_at     timestamptz,
    cancel_reason    varchar(200),
    idempotency_key  uuid,
    created_at       timestamptz   not null,
    created_by       uuid,
    updated_at       timestamptz   not null,
    updated_by       uuid,
    version          bigint        not null default 0,
    constraint fk_purchase_order_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint fk_purchase_order_fy foreign key (fy_id, tenant_id) references financial_year (id, tenant_id),
    constraint fk_purchase_order_party foreign key (party_id, tenant_id) references party (id, tenant_id),
    constraint ck_purchase_order_status check (status in ('DRAFT', 'ISSUED', 'CANCELLED')),
    constraint ck_purchase_order_doc_no check (length(btrim(doc_no)) between 1 and 40),
    constraint ck_purchase_order_expected check (expected_date is null or expected_date >= doc_date),
    constraint ck_purchase_order_notes check (notes is null or length(btrim(notes)) between 1 and 500),
    constraint ck_purchase_order_subtotal check (subtotal >= 0),
    -- issued_at: set exactly when the order was issued (a cancelled order keeps it if it had been issued).
    constraint ck_purchase_order_issued check (status <> 'DRAFT' or issued_at is null),
    constraint ck_purchase_order_issued_set check (status <> 'ISSUED' or issued_at is not null),
    constraint ck_purchase_order_cancelled check ((status = 'CANCELLED') = (cancelled_at is not null)),
    constraint ck_purchase_order_reason check ((status = 'CANCELLED') = (cancel_reason is not null)
        and (cancel_reason is null or length(btrim(cancel_reason)) between 1 and 200)),
    constraint uq_purchase_order_tenant_id unique (id, tenant_id),
    constraint uq_purchase_order_doc_no unique (tenant_id, branch_id, fy_id, doc_no)
);
-- A retried create (same Idempotency-Key) returns the first order instead of a second one.
create unique index ux_purchase_order_idempotency on purchase_order (tenant_id, idempotency_key)
    where idempotency_key is not null;
create index ix_purchase_order_list on purchase_order (tenant_id, doc_date desc, id desc);
create index ix_purchase_order_supplier on purchase_order (tenant_id, party_id, doc_date desc);
create index ix_purchase_order_branch on purchase_order (tenant_id, branch_id);
create index ix_purchase_order_status on purchase_order (tenant_id, status);

create table purchase_order_line (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    order_id    uuid          not null,
    line_no     integer       not null,
    item_id     uuid          not null references item (id),
    qty         numeric(14,3) not null,
    rate        numeric(18,4) not null,
    amount      numeric(18,4) not null,
    created_at  timestamptz   not null,
    created_by  uuid,
    updated_at  timestamptz   not null,
    updated_by  uuid,
    version     bigint        not null default 0,
    constraint fk_purchase_order_line_order foreign key (order_id, tenant_id)
        references purchase_order (id, tenant_id),
    constraint ck_purchase_order_line_no check (line_no >= 1),
    constraint ck_purchase_order_line_qty check (qty > 0 and qty < 100000),
    constraint ck_purchase_order_line_rate check (rate >= 0 and rate < 1000000),
    -- CALCULATIONS.md section 3: 4 decimals, half up (round() on numeric rounds half away from zero; all values >= 0).
    constraint ck_purchase_order_line_amount check (amount = round(qty * rate, 4)),
    constraint uq_purchase_order_line_no unique (order_id, line_no),
    constraint uq_purchase_order_line_item unique (order_id, item_id)
);
create index ix_purchase_order_line_item on purchase_order_line (tenant_id, item_id);
create index ix_purchase_order_line_order on purchase_order_line (tenant_id, order_id);

alter table purchase_order enable row level security;
create policy tenant_isolation on purchase_order using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table purchase_order_line enable row level security;
create policy tenant_isolation on purchase_order_line using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- ---------- document type for the number series (PLT-05) ----------
-- "the module that creates another document adds its row": the number comes from /admin/number-series.
insert into lookup_option (list_code, code, label, sort_order) values ('document_type', 'PO', 'Purchase order', 8);

-- ---------- permissions (seed) ----------
-- PAGES.md: Purchase orders and Add purchase order are both for OW BM IM. Viewing and changing are separate.
insert into permission (code, description) values
    ('purchase.order.view', 'See purchase orders'),
    ('purchase.order.manage', 'Create, issue and cancel purchase orders');
insert into role_permission (role, permission_code) values
    ('OWNER', 'purchase.order.view'),
    ('OWNER', 'purchase.order.manage'),
    ('BRANCH_MANAGER', 'purchase.order.view'),
    ('BRANCH_MANAGER', 'purchase.order.manage'),
    ('INVENTORY_MANAGER', 'purchase.order.view'),
    ('INVENTORY_MANAGER', 'purchase.order.manage');
