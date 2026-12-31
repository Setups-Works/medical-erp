-- Tax invoice for a stock transfer between two GSTINs (INV-08, GST). Registrations of one business are distinct persons
-- (CGST Act s.25(4)), so the transfer is a supply (Schedule I item 2) valued under Rule 28: where the receiver takes full
-- input tax credit, the value on the invoice is accepted. It has its own number series, keeps every name, GSTIN, HSN and
-- rate as they were, is never edited, and counts in GSTR-1 of the sender and in the input tax credit of the receiver.

insert into lookup_option (list_code, code, label, sort_order) values
    ('document_type', 'TTI', 'Transfer tax invoice', 48);

create table transfer_invoice (
    id                uuid          primary key,
    tenant_id         uuid          not null references tenant (id),
    transfer_id       uuid          not null,
    from_company_id   uuid          not null references company (id),
    to_company_id     uuid          not null references company (id),
    from_branch_id    uuid          not null references branch (id),
    to_branch_id      uuid          not null references branch (id),
    fy_id             uuid          not null references financial_year (id),
    doc_no            varchar(40)   not null,
    doc_date          date          not null,
    from_name         varchar(200)  not null,
    from_gstin        varchar(15)   not null,
    from_address      varchar(600)  not null,
    to_name           varchar(200)  not null,
    to_gstin          varchar(15)   not null,
    to_address        varchar(600)  not null,
    place_of_supply   varchar(2)    not null,
    inter_state       boolean       not null,
    taxable_total     numeric(18,4) not null,
    cgst_total        numeric(18,4) not null,
    sgst_total        numeric(18,4) not null,
    igst_total        numeric(18,4) not null,
    grand_total       numeric(18,4) not null,
    status            varchar(10)   not null default 'POSTED',
    cancelled_at      timestamptz,
    cancelled_by      uuid,
    cancel_reason     varchar(200),
    created_at        timestamptz   not null,
    created_by        uuid,
    updated_at        timestamptz   not null,
    updated_by        uuid,
    version           bigint        not null default 0,
    constraint fk_transfer_invoice_transfer foreign key (transfer_id, tenant_id) references stock_transfer (id, tenant_id),
    constraint uq_transfer_invoice_id_tenant unique (id, tenant_id),
    constraint uq_transfer_invoice_no unique (tenant_id, from_branch_id, fy_id, doc_no),
    constraint ck_transfer_invoice_status check (status in ('POSTED', 'CANCELLED')),
    constraint ck_transfer_invoice_cancelled check ((status = 'CANCELLED') = (cancelled_at is not null)
        and (status = 'CANCELLED') = (cancel_reason is not null)),
    constraint ck_transfer_invoice_gstins check (from_gstin <> to_gstin),
    -- IGST across states, CGST and SGST in equal halves within one.
    constraint ck_transfer_invoice_heads check (case when inter_state then cgst_total = 0 and sgst_total = 0
        else igst_total = 0 and cgst_total = sgst_total end),
    constraint ck_transfer_invoice_total check (taxable_total > 0
        and grand_total = taxable_total + cgst_total + sgst_total + igst_total)
);
-- A transfer has one live tax invoice.
create unique index ux_transfer_invoice_live on transfer_invoice (tenant_id, transfer_id) where status = 'POSTED';
create index ix_transfer_invoice_from on transfer_invoice (tenant_id, from_company_id, doc_date);
create index ix_transfer_invoice_to on transfer_invoice (tenant_id, to_company_id, doc_date);

create table transfer_invoice_line (
    id           uuid          primary key,
    tenant_id    uuid          not null references tenant (id),
    invoice_id   uuid          not null,
    line_no      integer       not null,
    item_id      uuid          not null,
    item_name    varchar(300)  not null,
    hsn          varchar(8)    not null,
    batch_no     varchar(40)   not null,
    expiry_date  date          not null,
    qty          numeric(18,4) not null,
    rate         numeric(18,4) not null,
    taxable      numeric(18,4) not null,
    gst_rate     numeric(7,3)  not null,
    cgst         numeric(18,4) not null,
    sgst         numeric(18,4) not null,
    igst         numeric(18,4) not null,
    constraint fk_transfer_invoice_line foreign key (invoice_id, tenant_id) references transfer_invoice (id, tenant_id),
    constraint uq_transfer_invoice_line unique (invoice_id, line_no),
    constraint ck_transfer_invoice_line check (qty > 0 and rate >= 0 and taxable >= 0 and gst_rate between 0 and 100
        and cgst >= 0 and sgst >= 0 and igst >= 0)
);

alter table transfer_invoice enable row level security;
create policy tenant_isolation on transfer_invoice using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table transfer_invoice_line enable row level security;
create policy tenant_isolation on transfer_invoice_line using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- The books: the sender is owed the invoice total by the receiver's registration, which nets to nothing across the business.
insert into system_ledger (system_code, name, kind, sort_order, group_code) values
    ('INTER_BRANCH', 'Inter-branch Account', 'ASSET', 65, 'CURRENT_ASSETS'),
    ('TRANSFER_OUTWARD', 'Branch Transfer Outward', 'INCOME', 66, 'SALES_ACCOUNTS'),
    ('TRANSFER_INWARD', 'Branch Transfer Inward', 'EXPENSE', 67, 'PURCHASE_ACCOUNTS');
insert into posting_event (event_code, label, note, sort_order) values
    ('BRANCH_TRANSFER', 'Transfer between two GSTINs', 'The tax goes to the output and input GST ledgers of a sale and a purchase.', 13);
insert into posting_role (event_code, role_code, label, allowed_kinds, sort_order) values
    ('BRANCH_TRANSFER', 'INTER_BRANCH', 'Owed between the registrations', 'ASSET,LIABILITY', 1),
    ('BRANCH_TRANSFER', 'OUTWARD', 'Goods sent (taxable value)', 'INCOME', 2),
    ('BRANCH_TRANSFER', 'INWARD', 'Goods received (taxable value)', 'EXPENSE', 3);
insert into system_posting_rule (event_code, role_code, ledger_system_code, effective_from) values
    ('BRANCH_TRANSFER', 'INTER_BRANCH', 'INTER_BRANCH', date '2000-01-01'),
    ('BRANCH_TRANSFER', 'OUTWARD', 'TRANSFER_OUTWARD', date '2000-01-01'),
    ('BRANCH_TRANSFER', 'INWARD', 'TRANSFER_INWARD', date '2000-01-01');
