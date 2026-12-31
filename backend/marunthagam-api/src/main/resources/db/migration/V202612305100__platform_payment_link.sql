-- ADM-10: online payment of MENO's own invoices through MENO's payment gateway.
create table platform_payment_link (
    id               uuid          primary key,
    invoice_id       uuid          not null references platform_invoice (id),
    tenant_id        uuid          not null references tenant (id),
    provider         varchar(20)   not null,
    provider_link_id varchar(60)   not null,
    url              varchar(300)  not null,
    amount           numeric(18,4) not null,
    status           varchar(12)   not null,
    created_by       uuid          not null,
    created_at       timestamptz   not null,
    checked_at       timestamptz,
    constraint uq_platform_payment_link_provider unique (provider, provider_link_id),
    constraint ck_platform_payment_link_provider check (provider in ('RAZORPAY')),
    constraint ck_platform_payment_link_amount check (amount > 0),
    constraint ck_platform_payment_link_status check (status in ('CREATED', 'PAID', 'CANCELLED', 'EXPIRED'))
);
create index ix_platform_payment_link_tenant on platform_payment_link (tenant_id, invoice_id);
-- One link at a time can be paid for an invoice.
create unique index uq_platform_payment_link_open on platform_payment_link (invoice_id) where status = 'CREATED';

-- Rows are written by the gateway code in the system scope; a business only reads its own.
alter table platform_payment_link enable row level security;
create policy platform_all on platform_payment_link using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
create policy tenant_read on platform_payment_link for select using (tenant_id = app_current_tenant());

-- A payment confirmed by the gateway has no staff member behind it.
alter table platform_invoice_payment alter column created_by drop not null;
alter table platform_invoice_payment add column source varchar(10) not null default 'MANUAL';
alter table platform_invoice_payment add constraint ck_platform_invoice_payment_source
    check (source in ('MANUAL', 'GATEWAY') and (source = 'GATEWAY' or created_by is not null));

insert into permission (code, description) values ('subscription.billing.pay', 'Pay MENO''s invoices online');
insert into role_permission (role, permission_code) values
    ('OWNER', 'subscription.billing.pay'),
    ('ACCOUNTANT', 'subscription.billing.pay');
