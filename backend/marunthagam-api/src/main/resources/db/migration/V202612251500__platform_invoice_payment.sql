-- ADM-10: payments MENO has received against its own invoices, and who in a business may see the bills.
create table platform_invoice_payment (
    id              uuid          primary key,
    invoice_id      uuid          not null references platform_invoice (id),
    tenant_id       uuid          references tenant (id),
    paid_on         date          not null,
    amount          numeric(18,4) not null,
    reference       varchar(100)  not null,
    idempotency_key uuid          not null,
    created_by      uuid          not null,
    created_at      timestamptz   not null,
    constraint uq_platform_invoice_payment_key unique (idempotency_key),
    constraint ck_platform_invoice_payment_amount check (amount > 0),
    constraint ck_platform_invoice_payment_reference check (length(btrim(reference)) > 0)
);
create index ix_platform_invoice_payment_tenant on platform_invoice_payment (tenant_id, invoice_id);

alter table platform_invoice_payment enable row level security;
create policy platform_all on platform_invoice_payment using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
create policy tenant_read on platform_invoice_payment for select using (tenant_id = app_current_tenant());

insert into permission (code, description) values ('subscription.billing.view', 'See MENO''s invoices and payments');
insert into role_permission (role, permission_code) values
    ('OWNER', 'subscription.billing.view'),
    ('ACCOUNTANT', 'subscription.billing.view');
