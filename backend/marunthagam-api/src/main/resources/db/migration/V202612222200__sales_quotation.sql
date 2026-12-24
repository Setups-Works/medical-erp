-- sales: quotation / estimate convertible to a bill (POS-19, /sales/quotations). A priced offer for a customer: the lines are priced and
-- taxed by the same engine as the counter bill when it is made (a snapshot), it is valid until a date, and it can be converted into a real
-- POS bill, which takes today's price, tax and stock (the quotation is not a tax document and reserves no stock). A quotation is never
-- edited: to change one, cancel it and make another. Builder's rules (RESEARCHED_ANSWERS.md, confidence C): validity default 7 days, at most
-- 90; document series QT; statuses OPEN, CONVERTED, CANCELLED (EXPIRED is OPEN past its date, worked out when read).
insert into lookup_option (list_code, code, label, sort_order) values ('document_type', 'QT', 'Quotation', 34);

create table quotation (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    branch_id       uuid          not null references branch (id),
    fy_id           uuid          not null references financial_year (id),
    doc_no          varchar(40)   not null,
    doc_date        date          not null,
    valid_until     date          not null,
    party_id        uuid,
    customer_name   varchar(200),
    notes           varchar(300),
    bill_discount_pct numeric(7,4) not null default 0,
    status          varchar(10)   not null default 'OPEN',
    subtotal        numeric(18,4) not null,
    discount        numeric(18,4) not null,
    taxable         numeric(18,4) not null,
    tax             numeric(18,4) not null,
    round_off       numeric(18,4) not null,
    grand_total     numeric(18,4) not null,
    converted_invoice_id uuid,
    converted_doc_no varchar(40),
    converted_at    timestamptz,
    converted_by    uuid,
    cancelled_at    timestamptz,
    cancelled_by    uuid,
    cancel_reason   varchar(200),
    idempotency_key uuid,
    created_at      timestamptz   not null,
    created_by      uuid,
    updated_at      timestamptz   not null,
    updated_by      uuid,
    version         bigint        not null default 0,
    constraint fk_quotation_party foreign key (party_id, tenant_id) references party (id, tenant_id),
    constraint uq_quotation_id_tenant unique (id, tenant_id),
    constraint uq_quotation_no unique (tenant_id, branch_id, fy_id, doc_no),
    constraint ck_quotation_status check (status in ('OPEN', 'CONVERTED', 'CANCELLED')),
    constraint ck_quotation_valid check (valid_until >= doc_date),
    constraint ck_quotation_discount check (bill_discount_pct >= 0 and bill_discount_pct <= 100),
    constraint ck_quotation_customer check (customer_name is null or (customer_name = btrim(customer_name) and char_length(customer_name) between 1 and 200 and customer_name !~ '[[:cntrl:]]')),
    constraint ck_quotation_notes check (notes is null or (notes = btrim(notes) and char_length(notes) between 1 and 300 and notes !~ '[[:cntrl:]]')),
    constraint ck_quotation_amounts check (subtotal >= 0 and discount >= 0 and taxable >= 0 and tax >= 0 and grand_total >= 0),
    constraint ck_quotation_converted check ((status = 'CONVERTED') = (converted_invoice_id is not null) and (status = 'CONVERTED') = (converted_at is not null)),
    constraint ck_quotation_cancelled check ((status = 'CANCELLED') = (cancelled_at is not null) and (status = 'CANCELLED') = (cancel_reason is not null)),
    constraint ck_quotation_reason check (cancel_reason is null or (cancel_reason = btrim(cancel_reason) and char_length(cancel_reason) between 3 and 200 and cancel_reason !~ '[[:cntrl:]]'))
);
create unique index ux_quotation_idem on quotation (tenant_id, idempotency_key) where idempotency_key is not null;
create index ix_quotation_list on quotation (tenant_id, branch_id, doc_date desc);

create table quotation_line (
    id            uuid          primary key,
    tenant_id     uuid          not null references tenant (id),
    quotation_id  uuid          not null,
    line_no       int           not null,
    item_id       uuid          not null,
    item_name     varchar(200)  not null,
    pack_label    varchar(100),
    hsn_code      varchar(20),
    qty           numeric(18,4) not null,
    loose_qty     numeric(18,4) not null default 0,
    mrp           numeric(18,4) not null,
    rate          numeric(18,4) not null,
    discount_pct  numeric(7,4)  not null default 0,
    gst_rate      numeric(7,4)  not null,
    taxable       numeric(18,4) not null,
    tax           numeric(18,4) not null,
    total         numeric(18,4) not null,
    constraint fk_quotation_line_header foreign key (quotation_id, tenant_id) references quotation (id, tenant_id),
    constraint fk_quotation_line_item foreign key (item_id, tenant_id) references item (id, tenant_id),
    constraint uq_quotation_line_no unique (quotation_id, line_no),
    constraint ck_quotation_line_qty check (qty >= 0 and loose_qty >= 0 and (qty > 0 or loose_qty > 0)),
    constraint ck_quotation_line_money check (mrp >= 0 and rate >= 0 and taxable >= 0 and tax >= 0 and total >= 0 and discount_pct >= 0 and discount_pct <= 100)
);
create index ix_quotation_line_item on quotation_line (tenant_id, item_id);

alter table quotation enable row level security;
create policy tenant_isolation on quotation using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table quotation_line enable row level security;
create policy tenant_isolation on quotation_line using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('sales.quotation.view', 'See quotations'),
    ('sales.quotation.manage', 'Make, cancel and convert quotations');
insert into role_permission (role, permission_code)
select r.role, p.code from (values ('OWNER'), ('BRANCH_MANAGER'), ('PHARMACIST'), ('BILLING_OPERATOR')) as r(role),
       (values ('sales.quotation.view'), ('sales.quotation.manage')) as p(code);
