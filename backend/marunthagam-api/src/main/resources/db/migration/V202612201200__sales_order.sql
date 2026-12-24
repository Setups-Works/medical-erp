-- sales: wholesale sales orders (WHS-01, /sales/orders). An order is what a customer or retailer asks for BEFORE the
-- bill: by phone, WhatsApp or a visit. It is NOT a tax document: no GST and no stock movement; a line is quantity x
-- agreed rate less the line discount, plus free quantity (a scheme), summed. Billing from an order (WHS-02) and
-- delivery (DOC-01, WHS-05) are separate pages and are not built here.
-- Lifecycle (closed state machine): DRAFT -> CONFIRMED -> CANCELLED, or DRAFT -> CANCELLED. Confirming runs the credit
-- check (PTY-07). A cancelled order is never edited or deleted; nothing is ever deleted.
-- Limits are mine (Prakalya to confirm): qty and free qty < 100000 with 3 decimals, rate < 1000000 with 4, discount 0..100
-- with 2 decimals, so a line stays under 10^11 and 200 lines fit numeric(18,4); no item twice on one order; reason <= 200,
-- notes <= 500. The number of lines (200) is configuration (meno.sales.order.max-lines), not a constraint.

create table sales_order (
    id                    uuid          primary key,
    tenant_id             uuid          not null references tenant (id),
    branch_id             uuid          not null,
    fy_id                 uuid          not null,
    doc_no                varchar(40)   not null,
    doc_date              date          not null,
    party_id              uuid          not null,
    source                varchar(20)   not null,
    expected_date         date,
    notes                 varchar(500),
    status                varchar(10)   not null default 'DRAFT',
    subtotal              numeric(18,4) not null default 0,
    credit_exposure       numeric(18,4),
    credit_override_used  boolean       not null default false,
    confirmed_at          timestamptz,
    cancelled_at          timestamptz,
    cancel_reason         varchar(200),
    idempotency_key       uuid,
    created_at            timestamptz   not null,
    created_by            uuid,
    updated_at            timestamptz   not null,
    updated_by            uuid,
    version               bigint        not null default 0,
    constraint fk_sales_order_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint fk_sales_order_fy foreign key (fy_id, tenant_id) references financial_year (id, tenant_id),
    constraint fk_sales_order_party foreign key (party_id, tenant_id) references party (id, tenant_id),
    constraint ck_sales_order_status check (status in ('DRAFT', 'CONFIRMED', 'CANCELLED')),
    constraint ck_sales_order_doc_no check (length(btrim(doc_no)) between 1 and 40),
    constraint ck_sales_order_source check (source ~ '^[A-Z_]{1,20}$'),
    constraint ck_sales_order_expected check (expected_date is null or expected_date >= doc_date),
    constraint ck_sales_order_notes check (notes is null or length(btrim(notes)) between 1 and 500),
    constraint ck_sales_order_subtotal check (subtotal >= 0),
    constraint ck_sales_order_confirmed check (status <> 'DRAFT' or confirmed_at is null),
    constraint ck_sales_order_confirmed_set check (status <> 'CONFIRMED' or confirmed_at is not null),
    constraint ck_sales_order_cancelled check ((status = 'CANCELLED') = (cancelled_at is not null)),
    constraint ck_sales_order_reason check ((status = 'CANCELLED') = (cancel_reason is not null)
        and (cancel_reason is null or length(btrim(cancel_reason)) between 1 and 200)),
    constraint uq_sales_order_tenant_id unique (id, tenant_id),
    constraint uq_sales_order_doc_no unique (tenant_id, branch_id, fy_id, doc_no)
);
create unique index ux_sales_order_idempotency on sales_order (tenant_id, idempotency_key)
    where idempotency_key is not null;
create index ix_sales_order_list on sales_order (tenant_id, doc_date desc, id desc);
create index ix_sales_order_customer on sales_order (tenant_id, party_id, status);
create index ix_sales_order_branch on sales_order (tenant_id, branch_id);
create index ix_sales_order_status on sales_order (tenant_id, status);

create table sales_order_line (
    id            uuid          primary key,
    tenant_id     uuid          not null references tenant (id),
    order_id      uuid          not null,
    line_no       integer       not null,
    item_id       uuid          not null references item (id),
    qty           numeric(14,3) not null,
    free_qty      numeric(14,3) not null default 0,
    rate          numeric(18,4) not null,
    discount_pct  numeric(5,2)  not null default 0,
    amount        numeric(18,4) not null,
    created_at    timestamptz   not null,
    created_by    uuid,
    updated_at    timestamptz   not null,
    updated_by    uuid,
    version       bigint        not null default 0,
    constraint fk_sales_order_line_order foreign key (order_id, tenant_id) references sales_order (id, tenant_id),
    constraint ck_sales_order_line_no check (line_no >= 1),
    constraint ck_sales_order_line_qty check (qty > 0 and qty < 100000),
    constraint ck_sales_order_line_free check (free_qty >= 0 and free_qty < 100000),
    constraint ck_sales_order_line_rate check (rate >= 0 and rate < 1000000),
    constraint ck_sales_order_line_discount check (discount_pct between 0 and 100),
    -- CALCULATIONS.md section 3: 4 decimals, half up (round() on numeric rounds half away from zero; all values >= 0).
    constraint ck_sales_order_line_amount check (amount = round(qty * rate * (100 - discount_pct) / 100, 4)),
    constraint uq_sales_order_line_no unique (order_id, line_no),
    constraint uq_sales_order_line_item unique (order_id, item_id)
);
create index ix_sales_order_line_item on sales_order_line (tenant_id, item_id);
create index ix_sales_order_line_order on sales_order_line (tenant_id, order_id);

alter table sales_order enable row level security;
create policy tenant_isolation on sales_order using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table sales_order_line enable row level security;
create policy tenant_isolation on sales_order_line using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- Number series document type (PLT-05); the number comes from /admin/number-series.
insert into lookup_option (list_code, code, label, sort_order) values ('document_type', 'SO', 'Sales order', 16);

-- How the order reached the business (a platform list, never a constant in code).
insert into lookup_option (list_code, code, label, sort_order) values
    ('order_source', 'PHONE', 'Phone call', 1),
    ('order_source', 'WHATSAPP', 'WhatsApp message', 2),
    ('order_source', 'VISIT', 'Visit or salesman', 3),
    ('order_source', 'OTHER', 'Other', 4);

-- Permissions (ADR-0014). PAGES.md: Sales orders is for OW BM WM; no wholesale manager role exists yet.
insert into permission (code, description) values
    ('sales.order.view', 'See sales orders'),
    ('sales.order.manage', 'Create, confirm and cancel sales orders');
insert into role_permission (role, permission_code) values
    ('OWNER', 'sales.order.view'),
    ('OWNER', 'sales.order.manage'),
    ('BRANCH_MANAGER', 'sales.order.view'),
    ('BRANCH_MANAGER', 'sales.order.manage');
