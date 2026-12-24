-- purchase: goods received note (GRN, PUR-03, /purchase/grn). A GRN is a RECORD of what physically arrived from a
-- supplier: per medicine the batch, expiry, MRP and the received / free / short / excess / damaged quantities.
-- It does NOT touch stock: there are no batch tables or stock ledger yet, so nothing is posted. Posting into batches
-- and inventory_movement, matching to a purchase order (PUR-14) and to the supplier bill come later.
-- Lifecycle (closed): DRAFT -> CANCELLED. No RECEIVED / POSTED status exists until stock does. Nothing is deleted.
-- Limits are mine (Prakalya to confirm): quantities < 100000 with 3 decimals, MRP > 0 and < 1000000, batch no 1 to 30
-- characters (VALIDATION_AND_BUSINESS_RULES.md), challan no <= 40, notes <= 500 (line notes <= 200), reason <= 200.
-- The number of lines allowed (200) is configuration (meno.purchase.grn.max-lines), not a constraint.

create table goods_receipt (
    id                    uuid          primary key,
    tenant_id             uuid          not null references tenant (id),
    branch_id             uuid          not null,
    fy_id                 uuid          not null,
    doc_no                varchar(40)   not null,
    doc_date              date          not null,
    party_id              uuid          not null,
    supplier_challan_no   varchar(40),
    supplier_challan_date date,
    notes                 varchar(500),
    status                varchar(10)   not null default 'DRAFT',
    cancelled_at          timestamptz,
    cancel_reason         varchar(200),
    idempotency_key       uuid,
    created_at            timestamptz   not null,
    created_by            uuid,
    updated_at            timestamptz   not null,
    updated_by            uuid,
    version               bigint        not null default 0,
    constraint fk_goods_receipt_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint fk_goods_receipt_fy foreign key (fy_id, tenant_id) references financial_year (id, tenant_id),
    constraint fk_goods_receipt_party foreign key (party_id, tenant_id) references party (id, tenant_id),
    constraint ck_goods_receipt_status check (status in ('DRAFT', 'CANCELLED')),
    constraint ck_goods_receipt_doc_no check (length(btrim(doc_no)) between 1 and 40),
    constraint ck_goods_receipt_challan_no check (supplier_challan_no is null
        or length(btrim(supplier_challan_no)) between 1 and 40),
    constraint ck_goods_receipt_challan_date check (supplier_challan_date is null or supplier_challan_date <= doc_date),
    constraint ck_goods_receipt_notes check (notes is null or length(btrim(notes)) between 1 and 500),
    constraint ck_goods_receipt_cancelled check ((status = 'CANCELLED') = (cancelled_at is not null)),
    constraint ck_goods_receipt_reason check ((status = 'CANCELLED') = (cancel_reason is not null)
        and (cancel_reason is null or length(btrim(cancel_reason)) between 1 and 200)),
    constraint uq_goods_receipt_tenant_id unique (id, tenant_id),
    constraint uq_goods_receipt_doc_no unique (tenant_id, branch_id, fy_id, doc_no)
);
-- A retried create (same Idempotency-Key) returns the first GRN instead of a second one.
create unique index ux_goods_receipt_idempotency on goods_receipt (tenant_id, idempotency_key)
    where idempotency_key is not null;
create index ix_goods_receipt_list on goods_receipt (tenant_id, doc_date desc, id desc);
create index ix_goods_receipt_supplier on goods_receipt (tenant_id, party_id, doc_date desc);
create index ix_goods_receipt_branch on goods_receipt (tenant_id, branch_id);
create index ix_goods_receipt_status on goods_receipt (tenant_id, status);

create table goods_receipt_line (
    id           uuid          primary key,
    tenant_id    uuid          not null references tenant (id),
    receipt_id   uuid          not null,
    line_no      integer       not null,
    item_id      uuid          not null references item (id),
    batch_no     varchar(30)   not null,
    mfg_date     date,
    expiry_date  date          not null,
    mrp          numeric(18,4) not null,
    received_qty numeric(14,3) not null default 0,
    free_qty     numeric(14,3) not null default 0,
    short_qty    numeric(14,3) not null default 0,
    excess_qty   numeric(14,3) not null default 0,
    damaged_qty  numeric(14,3) not null default 0,
    notes        varchar(200),
    created_at   timestamptz   not null,
    created_by   uuid,
    updated_at   timestamptz   not null,
    updated_by   uuid,
    version      bigint        not null default 0,
    constraint fk_goods_receipt_line_receipt foreign key (receipt_id, tenant_id)
        references goods_receipt (id, tenant_id),
    constraint ck_goods_receipt_line_no check (line_no >= 1),
    constraint ck_goods_receipt_line_batch check (length(btrim(batch_no)) between 1 and 30),
    constraint ck_goods_receipt_line_dates check (mfg_date is null or expiry_date > mfg_date),
    constraint ck_goods_receipt_line_mrp check (mrp > 0 and mrp < 1000000),
    constraint ck_goods_receipt_line_qty check (received_qty >= 0 and received_qty < 100000
        and free_qty >= 0 and free_qty < 100000 and short_qty >= 0 and short_qty < 100000
        and excess_qty >= 0 and excess_qty < 100000 and damaged_qty >= 0 and damaged_qty < 100000),
    -- Something must have arrived (good, free or damaged); damaged pieces are part of what was received;
    -- a line is short or excess, never both.
    constraint ck_goods_receipt_line_arrived check (received_qty + free_qty + damaged_qty > 0),
    constraint ck_goods_receipt_line_damaged check (damaged_qty <= received_qty),
    constraint ck_goods_receipt_line_short_excess check (short_qty = 0 or excess_qty = 0),
    constraint ck_goods_receipt_line_notes check (notes is null or length(btrim(notes)) between 1 and 200),
    constraint uq_goods_receipt_line_no unique (receipt_id, line_no)
);
-- A medicine + batch + expiry once per GRN (batch compared without case or surrounding spaces).
create unique index ux_goods_receipt_line_batch
    on goods_receipt_line (receipt_id, item_id, lower(btrim(batch_no)), expiry_date);
create index ix_goods_receipt_line_item on goods_receipt_line (tenant_id, item_id);
create index ix_goods_receipt_line_receipt on goods_receipt_line (tenant_id, receipt_id);

alter table goods_receipt enable row level security;
create policy tenant_isolation on goods_receipt using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table goods_receipt_line enable row level security;
create policy tenant_isolation on goods_receipt_line using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- ---------- document type for the number series (PLT-05) ----------
insert into lookup_option (list_code, code, label, sort_order) values ('document_type', 'GRN', 'Goods received note', 9);

-- ---------- permissions (seed) ----------
-- PAGES.md: Goods received note is for OW BM IM. Viewing and changing are separate.
insert into permission (code, description) values
    ('purchase.grn.view', 'See goods received notes'),
    ('purchase.grn.manage', 'Record and cancel goods received notes');
insert into role_permission (role, permission_code) values
    ('OWNER', 'purchase.grn.view'),
    ('OWNER', 'purchase.grn.manage'),
    ('BRANCH_MANAGER', 'purchase.grn.view'),
    ('BRANCH_MANAGER', 'purchase.grn.manage'),
    ('INVENTORY_MANAGER', 'purchase.grn.view'),
    ('INVENTORY_MANAGER', 'purchase.grn.manage');
