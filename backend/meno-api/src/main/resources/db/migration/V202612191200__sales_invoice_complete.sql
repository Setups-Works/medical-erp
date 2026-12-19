-- New sales invoice (/sales/invoices/new): printable document configuration and tax fields.
alter table sales_invoice
    add column if not exists print_template varchar(30) not null default 'A4',
    add column if not exists composition_scheme boolean not null default false,
    add column if not exists bill_of_supply boolean not null default false,
    add column if not exists tcs_pct numeric(7,4) not null default 0,
    add column if not exists tcs_amount numeric(18,4) not null default 0,
    add column if not exists tds_pct numeric(7,4) not null default 0,
    add column if not exists tds_amount numeric(18,4) not null default 0,
    add column if not exists buyer_dl_no varchar(40),
    add column if not exists seller_dl_no varchar(40),
    add column if not exists discount_snapshot jsonb;

alter table sales_invoice
    add constraint ck_sales_invoice_print_template
        check (print_template in ('THERMAL_2', 'THERMAL_3', 'A4', 'A5')),
    add constraint ck_sales_invoice_composition
        check ((composition_scheme and bill_of_supply) or (not composition_scheme and not bill_of_supply)),
    add constraint ck_sales_invoice_tcs_tds
        check (tcs_pct between 0 and 100 and tcs_amount >= 0 and tds_pct between 0 and 100 and tds_amount >= 0),
    add constraint ck_sales_invoice_dl
        check ((buyer_dl_no is null or length(btrim(buyer_dl_no)) between 1 and 40)
           and (seller_dl_no is null or length(btrim(seller_dl_no)) between 1 and 40));

alter table sales_line
    add column if not exists cash_discount_pct numeric(7,4) not null default 0,
    add column if not exists special_discount_pct numeric(7,4) not null default 0;

alter table sales_line
    add constraint ck_sales_line_cash_special
        check (cash_discount_pct between 0 and 100 and special_discount_pct between 0 and 100);

create table sales_print_template (
    id uuid primary key,
    tenant_id uuid not null references tenant(id),
    code varchar(30) not null,
    name varchar(100) not null,
    paper_size varchar(30) not null,
    active boolean not null default true,
    created_at timestamptz not null,
    created_by uuid,
    updated_at timestamptz not null,
    updated_by uuid,
    version bigint not null default 0,
    constraint ck_sales_print_template_code
        check (code in ('THERMAL_2', 'THERMAL_3', 'A4', 'A5')),
    constraint ck_sales_print_template_name
        check (length(btrim(name)) between 1 and 100),
    constraint ck_sales_print_template_paper
        check (paper_size in ('58_MM', '80_MM', 'A4', 'A5')),
    constraint uq_sales_print_template_tenant_code unique (tenant_id, code)
);
create index ix_sales_print_template_tenant on sales_print_template(tenant_id, active);
alter table sales_print_template enable row level security;
create policy tenant_isolation on sales_print_template
    using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into sales_print_template
    (id, tenant_id, code, name, paper_size, active, created_at, updated_at)
select gen_random_uuid(), t.id, v.code, v.name, v.paper_size, true, clock_timestamp(), clock_timestamp()
from tenant t
cross join (values
    ('THERMAL_2', 'Thermal 2 inch', '58_MM'),
    ('THERMAL_3', 'Thermal 3 inch', '80_MM'),
    ('A4', 'A4 invoice', 'A4'),
    ('A5', 'A5 invoice', 'A5')
) as v(code, name, paper_size)
on conflict (tenant_id, code) do nothing;

insert into permission (code, description) values
    ('sales.invoice.create', 'Create draft sales invoices'),
    ('sales.invoice.post', 'Post sales invoices and issue stock');

insert into role_permission (role, permission_code) values
    ('OWNER', 'sales.invoice.create'),
    ('OWNER', 'sales.invoice.post'),
    ('BRANCH_MANAGER', 'sales.invoice.create'),
    ('BRANCH_MANAGER', 'sales.invoice.post'),
    ('PHARMACIST', 'sales.invoice.create'),
    ('PHARMACIST', 'sales.invoice.post'),
    ('BILLING_OPERATOR', 'sales.invoice.create'),
    ('BILLING_OPERATOR', 'sales.invoice.post');
