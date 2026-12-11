-- sales: the sales invoice header and lines (DATA_MODEL.md "purchase / sales / returns") and the permission the
-- Sales invoice list (/sales/invoices, POS-20, P4) needs. This is the READ SIDE foundation only: POS billing, posting
-- (price -> tax -> stock -> number), credit notes and printing are NOT built, so nothing creates an invoice yet. Until
-- they are, the table is legitimately empty and the list shows its empty state; only tests insert rows.
-- Kept to the columns the list and the later details page read. Not here yet (they come with POS billing): walkin
-- jsonb, doctor_id, prescription_id, device_id, origin, einvoice_irn, the wholesale transport fields, salesman_id,
-- terms_id, place_of_supply, party_snapshot, reversed_by_id, the section of a line.
-- Rules in this file are mine (Prakalya to confirm): the lifecycle is DRAFT -> POSTED -> CANCELLED (a posted invoice is
-- never edited or deleted; it is cancelled through a credit note, AGENTS.md rule 6) and DRAFT -> CANCELLED is NOT
-- allowed (a draft that is not wanted is simply never posted); a walk-in customer is `party_id` null with the name
-- typed at the counter kept in `customer_name`; money columns follow the purchase documents.

create table sales_invoice (
    id                 uuid          primary key,
    tenant_id          uuid          not null references tenant (id),
    branch_id          uuid          not null,
    company_id         uuid          not null,
    fy_id              uuid          not null,
    doc_no             varchar(40)   not null,
    doc_date           date          not null,
    sale_type          varchar(10)   not null default 'RETAIL',
    party_id           uuid,
    customer_name      varchar(200),
    customer_gstin     varchar(15),
    payment_mode_label varchar(50),
    status             varchar(10)   not null default 'DRAFT',
    gross_total        numeric(18,4) not null default 0,
    discount_total     numeric(18,4) not null default 0,
    taxable_total      numeric(18,4) not null default 0,
    cgst_total         numeric(18,4) not null default 0,
    sgst_total         numeric(18,4) not null default 0,
    igst_total         numeric(18,4) not null default 0,
    cess_total         numeric(18,4) not null default 0,
    round_off          numeric(18,4) not null default 0,
    grand_total        numeric(18,4) not null default 0,
    idempotency_key    uuid,
    posted_at          timestamptz,
    cancelled_at       timestamptz,
    cancel_reason      varchar(200),
    created_at         timestamptz   not null,
    created_by         uuid,
    updated_at         timestamptz   not null,
    updated_by         uuid,
    version            bigint        not null default 0,
    constraint fk_sales_invoice_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint fk_sales_invoice_company foreign key (company_id, tenant_id) references company (id, tenant_id),
    constraint fk_sales_invoice_fy foreign key (fy_id, tenant_id) references financial_year (id, tenant_id),
    constraint fk_sales_invoice_party foreign key (party_id, tenant_id) references party (id, tenant_id),
    constraint ck_sales_invoice_status check (status in ('DRAFT', 'POSTED', 'CANCELLED')),
    constraint ck_sales_invoice_sale_type check (sale_type in ('RETAIL', 'WHOLESALE')),
    constraint ck_sales_invoice_doc_no check (length(btrim(doc_no)) between 1 and 40),
    constraint ck_sales_invoice_customer_name check (customer_name is null
        or (length(btrim(customer_name)) between 1 and 200 and customer_name !~ '[[:cntrl:]]')),
    constraint ck_sales_invoice_customer_gstin check (customer_gstin is null
        or customer_gstin ~ '^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$'),
    constraint ck_sales_invoice_payment_label check (payment_mode_label is null
        or length(btrim(payment_mode_label)) between 1 and 50),
    constraint ck_sales_invoice_amounts check (gross_total >= 0 and discount_total >= 0 and taxable_total >= 0
        and cgst_total >= 0 and sgst_total >= 0 and igst_total >= 0 and cess_total >= 0 and grand_total >= 0),
    -- posted_at is set from the moment the invoice is posted, so also on a cancelled one; null exactly while DRAFT.
    constraint ck_sales_invoice_posted check ((status = 'DRAFT') = (posted_at is null)),
    constraint ck_sales_invoice_cancelled check ((status = 'CANCELLED') = (cancelled_at is not null)),
    constraint ck_sales_invoice_cancel_reason check ((status = 'CANCELLED') = (cancel_reason is not null)
        and (cancel_reason is null or length(btrim(cancel_reason)) between 1 and 200)),
    constraint uq_sales_invoice_tenant_id unique (id, tenant_id),
    constraint uq_sales_invoice_branch unique (id, tenant_id, branch_id),
    constraint uq_sales_invoice_doc_no unique (tenant_id, branch_id, fy_id, doc_no)
);
create unique index ux_sales_invoice_idempotency on sales_invoice (tenant_id, idempotency_key)
    where idempotency_key is not null;
create index ix_sales_invoice_list on sales_invoice (tenant_id, doc_date desc, id desc);
create index ix_sales_invoice_branch on sales_invoice (tenant_id, branch_id, doc_date desc);
create index ix_sales_invoice_party on sales_invoice (tenant_id, party_id, doc_date desc) where party_id is not null;
create index ix_sales_invoice_status on sales_invoice (tenant_id, status);

create table sales_line (
    id            uuid          primary key,
    tenant_id     uuid          not null references tenant (id),
    branch_id     uuid          not null,
    invoice_id    uuid          not null,
    line_no       integer       not null,
    item_id       uuid          not null references item (id),
    item_name     varchar(200)  not null,
    batch_id      uuid,
    batch_no      varchar(40),
    expiry_date   date,
    qty           numeric(18,4) not null,
    free_qty      numeric(18,4) not null default 0,
    mrp           numeric(18,4),
    rate          numeric(18,4) not null,
    discount_pct  numeric(7,4)  not null default 0,
    discount      numeric(18,4) not null default 0,
    gst_rate      numeric(7,4)  not null,
    taxable       numeric(18,4) not null,
    cgst          numeric(18,4) not null default 0,
    sgst          numeric(18,4) not null default 0,
    igst          numeric(18,4) not null default 0,
    line_total    numeric(18,4) not null,
    created_at    timestamptz   not null,
    created_by    uuid,
    updated_at    timestamptz   not null,
    updated_by    uuid,
    version       bigint        not null default 0,
    -- the line is in the same branch as its invoice and sells from a batch of that branch
    constraint fk_sales_line_invoice foreign key (invoice_id, tenant_id, branch_id)
        references sales_invoice (id, tenant_id, branch_id),
    constraint fk_sales_line_batch foreign key (batch_id, tenant_id, branch_id)
        references batch (id, tenant_id, branch_id),
    constraint ck_sales_line_no check (line_no >= 1),
    constraint ck_sales_line_item_name check (length(btrim(item_name)) between 1 and 200),
    constraint ck_sales_line_batch_no check (batch_no is null or length(btrim(batch_no)) between 1 and 40),
    constraint ck_sales_line_qty check (qty > 0 and free_qty >= 0),
    constraint ck_sales_line_money check (rate >= 0 and discount >= 0 and taxable >= 0 and cgst >= 0 and sgst >= 0
        and igst >= 0 and line_total >= 0 and (mrp is null or mrp >= 0)),
    constraint ck_sales_line_discount_pct check (discount_pct between 0 and 100),
    constraint ck_sales_line_gst_rate check (gst_rate >= 0),
    constraint uq_sales_line_no unique (invoice_id, line_no)
);
create index ix_sales_line_invoice on sales_line (tenant_id, invoice_id);
create index ix_sales_line_item on sales_line (tenant_id, item_id);

alter table sales_invoice enable row level security;
create policy tenant_isolation on sales_invoice using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table sales_line enable row level security;
create policy tenant_isolation on sales_line using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- ---------- permission (seed) ----------
-- PAGES.md: Sales invoice list is for OW BM PH BO AC AU. There is no AUDITOR role yet, so it is not seeded here;
-- give sales.invoice.view to it when the role exists. The permission module 'sales' exists since V202612061300.
insert into permission (code, description) values
    ('sales.invoice.view', 'See sales invoices');
insert into role_permission (role, permission_code) values
    ('OWNER', 'sales.invoice.view'),
    ('BRANCH_MANAGER', 'sales.invoice.view'),
    ('PHARMACIST', 'sales.invoice.view'),
    ('BILLING_OPERATOR', 'sales.invoice.view'),
    ('ACCOUNTANT', 'sales.invoice.view');
