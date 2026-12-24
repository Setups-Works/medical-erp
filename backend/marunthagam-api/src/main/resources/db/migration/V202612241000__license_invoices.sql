-- subscription: MENO's GST invoices for license sales (LIC-11; the platform billing record ADM-10 will show).
-- Tax rate, service code and supplier details are data typed by staff (R-36): no row, no invoice.
create table platform_billing_profile (
    id             uuid         primary key,
    effective_from date         not null,
    legal_name     varchar(200) not null,
    address        varchar(500) not null,
    gstin          char(15)     not null,
    sac_code       varchar(8)   not null,
    gst_rate       numeric(5,2) not null,
    invoice_prefix varchar(4)   not null,
    credit_prefix  varchar(4)   not null,
    created_by     uuid         not null,
    created_at     timestamptz  not null,
    constraint ck_billing_gstin check (gstin ~ '^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$'),
    constraint ck_billing_sac check (sac_code ~ '^[0-9]{6,8}$'),
    constraint ck_billing_rate check (gst_rate >= 0 and gst_rate <= 100),
    constraint ck_billing_prefix check (invoice_prefix ~ '^[A-Z0-9]{1,4}$' and credit_prefix ~ '^[A-Z0-9]{1,4}$'
        and invoice_prefix <> credit_prefix)
);

-- Consecutive numbers per financial year and kind (CGST Rules r. 46(b), R-04); taken in the invoice's transaction.
create table platform_invoice_series (
    fy          char(5)    not null,
    kind        varchar(12) not null,
    last_number int        not null,
    primary key (fy, kind)
);

create table platform_invoice (
    id               uuid          primary key,
    kind             varchar(12)   not null,
    number           varchar(16)   not null,
    fy               char(5)       not null,
    issued_on        date          not null,
    license_id       uuid          not null references license (id),
    tenant_id        uuid          references tenant (id),
    original_id      uuid          references platform_invoice (id),
    idempotency_key  uuid          not null,
    supplier_name    varchar(200)  not null,
    supplier_address varchar(500)  not null,
    supplier_gstin   char(15)      not null,
    buyer_name       varchar(200)  not null,
    buyer_address    varchar(500)  not null,
    buyer_gstin      char(15),
    buyer_state_code char(2)       not null references state (code),
    buyer_state_name varchar(100)  not null,
    description      varchar(300)  not null,
    sac_code         varchar(8)    not null,
    gst_rate         numeric(5,2)  not null,
    taxable          numeric(18,4) not null,
    cgst             numeric(18,4) not null,
    sgst             numeric(18,4) not null,
    igst             numeric(18,4) not null,
    total            numeric(18,4) not null,
    reason           varchar(300),
    created_by       uuid          not null,
    created_at       timestamptz   not null,
    constraint uq_platform_invoice_number unique (fy, number),
    constraint uq_platform_invoice_idempotency unique (idempotency_key),
    constraint uq_platform_invoice_original unique (original_id),
    constraint ck_platform_invoice_kind check (kind in ('INVOICE', 'CREDIT_NOTE')),
    constraint ck_platform_invoice_credit check ((kind = 'CREDIT_NOTE') = (original_id is not null)
        and (kind <> 'CREDIT_NOTE' or reason is not null)),
    constraint ck_platform_invoice_amounts check (taxable > 0 and cgst >= 0 and sgst >= 0 and igst >= 0
        and total = taxable + cgst + sgst + igst and (igst = 0 or (cgst = 0 and sgst = 0)))
);
create index ix_platform_invoice_license on platform_invoice (license_id, created_at desc);
create index ix_platform_invoice_tenant on platform_invoice (tenant_id, issued_on desc);

create or replace function platform_invoice_insert_only() returns trigger language plpgsql as $$
begin
    raise exception '% is insert-only', tg_table_name using errcode = 'P0001';
end
$$;
create trigger trg_platform_invoice_insert_only before update or delete on platform_invoice
    for each row execute function platform_invoice_insert_only();
create trigger trg_platform_billing_profile_insert_only before update or delete on platform_billing_profile
    for each row execute function platform_invoice_insert_only();

alter table platform_billing_profile enable row level security;
create policy platform_all on platform_billing_profile using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
alter table platform_invoice_series enable row level security;
create policy platform_all on platform_invoice_series using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
alter table platform_invoice enable row level security;
create policy platform_all on platform_invoice using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
create policy tenant_read on platform_invoice for select using (tenant_id = app_current_tenant());

insert into platform_permission (code, label, sort_order) values
    ('platform.billing.manage', 'Set MENO''s own GST details used on license invoices', 820);
insert into platform_user_permission (user_id, permission_code)
    select user_id, 'platform.billing.manage' from platform_user_permission
    where permission_code = 'platform.license.manage'
    on conflict do nothing;
