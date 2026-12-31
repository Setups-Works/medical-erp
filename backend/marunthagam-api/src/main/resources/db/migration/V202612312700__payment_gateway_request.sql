-- POS-08: a payment asked for at the counter through the business's own Razorpay account (a payment link shown as a QR).
-- It is evidence for the cashier, not a posting: the bill's own payment row carries the provider's payment id.
create table payment_gateway_request (
    id                  uuid          primary key,
    tenant_id           uuid          not null references tenant (id),
    branch_id           uuid          not null references branch (id),
    idempotency_key     varchar(64)   not null,
    amount              numeric(18,4) not null,
    provider_link_id    varchar(60),
    url                 varchar(500),
    status              varchar(12)   not null,
    provider_payment_id varchar(40),
    paid_at             timestamptz,
    created_at          timestamptz   not null,
    created_by          uuid          not null,
    updated_at          timestamptz   not null,
    updated_by          uuid          not null,
    version             bigint        not null default 0,
    constraint uq_payment_gateway_request_key unique (tenant_id, idempotency_key),
    constraint ck_payment_gateway_request_amount check (amount >= 1),
    constraint ck_payment_gateway_request_status
        check (status in ('STARTING', 'WAITING', 'PAID', 'CANCELLED', 'EXPIRED', 'FAILED')),
    constraint ck_payment_gateway_request_link
        check (status in ('STARTING', 'FAILED') or (provider_link_id is not null and url is not null)),
    constraint ck_payment_gateway_request_paid
        check ((status = 'PAID') = (provider_payment_id is not null and paid_at is not null))
);
create index ix_payment_gateway_request_branch on payment_gateway_request (tenant_id, branch_id, created_at desc);
alter table payment_gateway_request enable row level security;
create policy tenant_isolation on payment_gateway_request using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
