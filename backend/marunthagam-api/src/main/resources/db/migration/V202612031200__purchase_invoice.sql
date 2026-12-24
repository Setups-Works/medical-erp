-- purchase: the purchase invoice header and lines (DATA_MODEL.md "purchase / sales / returns"), kept to the columns
-- the supplier Purchase history / register (RPT-03, /masters/suppliers/[id]/purchases) reads. Nothing creates
-- invoices yet: entry, posting, batches and stock movements come with the Purchase invoice pages (PUR-xx, Kamesh).
-- Money is numeric(18,4); a posted document is never edited (reversed instead), so the header carries its own totals.
-- status is the closed lifecycle of DATA_MODEL.md, not a business list.

create table purchase_invoice (
    id                     uuid          primary key,
    tenant_id              uuid          not null references tenant (id),
    branch_id              uuid          not null references branch (id),
    fy_id                  uuid          not null references financial_year (id),
    doc_no                 varchar(40)   not null,
    doc_date               date          not null,
    party_id               uuid          not null,
    supplier_invoice_no    varchar(40)   not null,
    supplier_invoice_date  date          not null,
    status                 varchar(10)   not null default 'DRAFT',
    taxable_total          numeric(18,4) not null default 0,
    cgst_total             numeric(18,4) not null default 0,
    sgst_total             numeric(18,4) not null default 0,
    igst_total             numeric(18,4) not null default 0,
    cess_total             numeric(18,4) not null default 0,
    discount_total         numeric(18,4) not null default 0,
    round_off              numeric(18,4) not null default 0,
    grand_total            numeric(18,4) not null default 0,
    posted_at              timestamptz,
    created_at             timestamptz   not null,
    created_by             uuid,
    updated_at             timestamptz   not null,
    updated_by             uuid,
    version                bigint        not null default 0,
    constraint fk_purchase_invoice_party foreign key (party_id, tenant_id) references party (id, tenant_id),
    constraint ck_purchase_invoice_status check (status in ('DRAFT', 'POSTED', 'REVERSED')),
    constraint ck_purchase_invoice_doc_no check (length(btrim(doc_no)) between 1 and 40),
    constraint ck_purchase_invoice_supplier_no check (length(btrim(supplier_invoice_no)) between 1 and 40),
    constraint ck_purchase_invoice_amounts check (taxable_total >= 0 and cgst_total >= 0 and sgst_total >= 0
        and igst_total >= 0 and cess_total >= 0 and discount_total >= 0),
    constraint ck_purchase_invoice_posted check ((status = 'DRAFT') = (posted_at is null)),
    constraint uq_purchase_invoice_tenant_id unique (id, tenant_id),
    constraint uq_purchase_invoice_doc_no unique (tenant_id, branch_id, fy_id, doc_no)
);

-- Module rule: one supplier invoice number per supplier and financial year (a reversed one may be entered again).
create unique index ux_purchase_invoice_supplier_no
    on purchase_invoice (tenant_id, party_id, fy_id, lower(btrim(supplier_invoice_no))) where status <> 'REVERSED';
create index ix_purchase_invoice_supplier_date on purchase_invoice (tenant_id, party_id, doc_date desc, id desc);
create index ix_purchase_invoice_branch on purchase_invoice (tenant_id, branch_id);

create table purchase_line (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    invoice_id  uuid          not null,
    line_no     integer       not null,
    item_id     uuid          not null references item (id),
    qty         numeric(14,3) not null,
    free_qty    numeric(14,3) not null default 0,
    rate        numeric(18,4) not null,
    mrp         numeric(18,4),
    discount_pct numeric(7,4) not null default 0,
    taxable     numeric(18,4) not null,
    gst_rate    numeric(7,4)  not null,
    cgst        numeric(18,4) not null default 0,
    sgst        numeric(18,4) not null default 0,
    igst        numeric(18,4) not null default 0,
    line_total  numeric(18,4) not null,
    created_at  timestamptz   not null,
    created_by  uuid,
    updated_at  timestamptz   not null,
    updated_by  uuid,
    version     bigint        not null default 0,
    constraint fk_purchase_line_invoice foreign key (invoice_id, tenant_id)
        references purchase_invoice (id, tenant_id),
    constraint ck_purchase_line_qty check (qty > 0 and free_qty >= 0),
    constraint ck_purchase_line_money check (rate >= 0 and taxable >= 0 and cgst >= 0 and sgst >= 0 and igst >= 0
        and line_total >= 0 and (mrp is null or mrp >= 0)),
    constraint ck_purchase_line_discount check (discount_pct between 0 and 100),
    constraint ck_purchase_line_gst_rate check (gst_rate >= 0),
    constraint uq_purchase_line_no unique (invoice_id, line_no)
);
create index ix_purchase_line_tenant_item on purchase_line (tenant_id, item_id);
create index ix_purchase_line_invoice on purchase_line (tenant_id, invoice_id);

alter table purchase_invoice enable row level security;
create policy tenant_isolation on purchase_invoice using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table purchase_line enable row level security;
create policy tenant_isolation on purchase_line using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- ---------- permission (seed) ----------
insert into permission_module (code, label, sort_order) values ('reporting', 'Reports', 6);
-- PAGES.md: Supplier transactions is for OW BM IM AC.
insert into permission (code, description) values
    ('reporting.purchase.view', 'See purchase history and the purchase register');
insert into role_permission (role, permission_code) values
    ('OWNER', 'reporting.purchase.view'),
    ('BRANCH_MANAGER', 'reporting.purchase.view'),
    ('INVENTORY_MANAGER', 'reporting.purchase.view'),
    ('ACCOUNTANT', 'reporting.purchase.view');
