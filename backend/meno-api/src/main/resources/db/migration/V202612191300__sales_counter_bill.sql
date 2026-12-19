-- Counter billing (/sales/pos, POS-01..07, POS-28, PRC-07, PRC-08, PRC-14, Hub #1298 / #1299): what a posted counter
-- bill needs beyond V202612082000. A posted bill is immutable: nothing here is updated after it is posted.
alter table sales_invoice
    add column bill_discount_total numeric(18,4) not null default 0,
    add column tendered_total      numeric(18,4) not null default 0,
    add column change_due          numeric(18,4) not null default 0,
    add column prescription_id     uuid,
    add constraint ck_sales_invoice_bill_amounts check (bill_discount_total >= 0 and tendered_total >= 0
        and change_due >= 0);

-- Snapshots for the line columns (POS-28), the loose sale (POS-04) and a passed-over earlier batch (INV-18).
alter table sales_line
    add column hsn_code             varchar(8),
    add column manufacturer_name    varchar(200),
    add column pack_label           varchar(100),
    add column schedule_code        varchar(10),
    add column loose_qty            numeric(18,4),
    add column fefo_override_reason varchar(200),
    add column bill_discount        numeric(18,4) not null default 0,
    add column cess_rate            numeric(7,4)  not null default 0,
    add column cess                 numeric(18,4) not null default 0,
    add constraint ck_sales_line_extra check (bill_discount >= 0 and cess_rate >= 0 and cess >= 0
        and (loose_qty is null or loose_qty > 0));

-- How a bill was paid (POS-07). CASH amounts are what stays with the shop (the change is on the invoice).
create table sales_payment (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    branch_id   uuid          not null,
    invoice_id  uuid          not null,
    line_no     integer       not null,
    tender      varchar(10)   not null,
    amount      numeric(18,4) not null,
    reference   varchar(40),
    created_at  timestamptz   not null,
    created_by  uuid,
    updated_at  timestamptz   not null,
    updated_by  uuid,
    version     bigint        not null default 0,
    constraint fk_sales_payment_invoice foreign key (invoice_id, tenant_id, branch_id)
        references sales_invoice (id, tenant_id, branch_id),
    constraint ck_sales_payment_tender check (tender in ('CASH', 'UPI', 'CARD', 'WALLET', 'CREDIT')),
    constraint ck_sales_payment_amount check (amount > 0),
    constraint ck_sales_payment_reference check (reference is null
        or (length(btrim(reference)) between 1 and 40 and reference !~ '[[:cntrl:]]')),
    constraint uq_sales_payment_line unique (invoice_id, line_no)
);
create index ix_sales_payment_invoice on sales_payment (tenant_id, invoice_id);
alter table sales_payment enable row level security;
create policy tenant_isolation on sales_payment using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- The tender names the screen shows. The codes are closed (the CHECK above); only the label is data.
insert into lookup_option (list_code, code, label, sort_order) values
    ('pos_tender', 'CASH', 'Cash', 1),
    ('pos_tender', 'UPI', 'UPI', 2),
    ('pos_tender', 'CARD', 'Card', 3),
    ('pos_tender', 'WALLET', 'Wallet', 4),
    ('pos_tender', 'CREDIT', 'Credit (pay later)', 5);

insert into permission (code, description) values
    ('sales.bill.create', 'Make counter bills'),
    ('sales.bill.fefo-override', 'Sell a batch other than the earliest expiry, with a reason');
insert into role_permission (role, permission_code) values
    ('OWNER', 'sales.bill.create'),
    ('BRANCH_MANAGER', 'sales.bill.create'),
    ('PHARMACIST', 'sales.bill.create'),
    ('BILLING_OPERATOR', 'sales.bill.create'),
    ('OWNER', 'sales.bill.fefo-override'),
    ('BRANCH_MANAGER', 'sales.bill.fefo-override'),
    ('PHARMACIST', 'sales.bill.fefo-override');
