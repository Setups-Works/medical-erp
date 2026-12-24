-- ADM-01: each business's own payment-link provider connection. Secrets are sealed like the WhatsApp ones.
create table payment_gateway_connection (
    id                uuid         primary key,
    tenant_id         uuid         not null references tenant (id),
    provider          varchar(20)  not null,
    key_id            varchar(60)  not null,
    secret_ciphertext bytea        not null,
    secret_nonce      bytea        not null,
    wrapped_data_key  bytea        not null,
    wrapping_key_id   varchar(100) not null,
    enabled           boolean      not null default false,
    last_ok_at        timestamptz,
    last_error        varchar(300),
    updated_at        timestamptz  not null,
    updated_by        uuid,
    constraint uq_payment_gateway_tenant unique (tenant_id),
    constraint ck_payment_gateway_provider check (provider in ('RAZORPAY'))
);
alter table payment_gateway_connection enable row level security;
create policy tenant_isolation on payment_gateway_connection using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
insert into permission (code, description) values ('payment.gateway.manage', 'Connect and test the payment link provider');
insert into role_permission (role, permission_code) values ('OWNER', 'payment.gateway.manage');
