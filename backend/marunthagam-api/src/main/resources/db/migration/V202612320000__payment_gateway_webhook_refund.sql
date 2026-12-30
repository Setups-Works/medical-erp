-- POS-08: Razorpay tells us about payments by itself (signed webhook), a paid request is tied to its bill, and money goes back online.

-- One webhook per business. The id is in the address Razorpay calls; the secret is ours, sealed, and shown once.
create table payment_gateway_webhook (
    id                uuid         primary key,
    tenant_id         uuid         not null references tenant (id),
    secret_ciphertext bytea        not null,
    secret_nonce      bytea        not null,
    wrapped_data_key  bytea        not null,
    wrapping_key_id   varchar(100) not null,
    last_event_at     timestamptz,
    created_at        timestamptz  not null,
    created_by        uuid,
    updated_at        timestamptz  not null,
    updated_by        uuid,
    version           bigint       not null default 0,
    constraint uq_payment_gateway_webhook_tenant unique (tenant_id)
);
alter table payment_gateway_webhook enable row level security;
create policy tenant_isolation on payment_gateway_webhook using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- The bill a paid request paid for, and how much of it that bill used. Set by the server when either side arrives.
alter table payment_gateway_request add column invoice_id uuid references sales_invoice (id);
alter table payment_gateway_request add column invoice_no varchar(40);
alter table payment_gateway_request add column billed_amount numeric(18,4);
alter table payment_gateway_request add constraint ck_payment_gateway_request_bill check (
    (invoice_id is null) = (invoice_no is null) and (invoice_id is null) = (billed_amount is null)
    and (invoice_id is null or (status = 'PAID' and billed_amount > 0)));
alter table payment_gateway_request add constraint uq_payment_gateway_request_tenant unique (id, tenant_id);
create unique index uq_payment_gateway_request_payment on payment_gateway_request (tenant_id, provider_payment_id)
    where provider_payment_id is not null;
create index ix_payment_gateway_request_link on payment_gateway_request (tenant_id, provider_link_id);

-- STARTING: sent, no answer seen yet (the money may be on its way). PENDING: Razorpay took it. A refund of money that is on a
-- bill names the posted credit note it pays out; money never put on a bill needs none.
create table payment_gateway_refund (
    id                 uuid          primary key,
    tenant_id          uuid          not null references tenant (id),
    request_id         uuid          not null,
    credit_note_id     uuid          references sales_credit_note (id),
    credit_note_no     varchar(40),
    idempotency_key    varchar(64)   not null,
    amount             numeric(18,4) not null,
    reason             varchar(200)  not null,
    status             varchar(12)   not null,
    provider_refund_id varchar(40),
    failure            varchar(200),
    created_at         timestamptz   not null,
    created_by         uuid          not null,
    updated_at         timestamptz   not null,
    updated_by         uuid,
    version            bigint        not null default 0,
    constraint fk_payment_gateway_refund_request foreign key (request_id, tenant_id) references payment_gateway_request (id, tenant_id),
    constraint uq_payment_gateway_refund_key unique (tenant_id, idempotency_key),
    constraint ck_payment_gateway_refund_amount check (amount >= 1),
    constraint ck_payment_gateway_refund_reason check (reason = btrim(reason) and reason <> '' and reason !~ '[[:cntrl:]]'),
    constraint ck_payment_gateway_refund_status check (status in ('STARTING', 'PENDING', 'PROCESSED', 'FAILED')),
    constraint ck_payment_gateway_refund_sent check (status in ('STARTING', 'FAILED') or provider_refund_id is not null),
    constraint ck_payment_gateway_refund_note check ((credit_note_id is null) = (credit_note_no is null))
);
create index ix_payment_gateway_refund_request on payment_gateway_refund (tenant_id, request_id);
create index ix_payment_gateway_refund_note on payment_gateway_refund (tenant_id, credit_note_id) where credit_note_id is not null;
create index ix_payment_gateway_refund_provider on payment_gateway_refund (tenant_id, provider_refund_id);
alter table payment_gateway_refund enable row level security;
create policy tenant_isolation on payment_gateway_refund using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('payment.online.view', 'See the payments customers made online through Razorpay'),
    ('payment.online.refund', 'Send an online payment back to the customer');
insert into role_permission (role, permission_code) values
    ('OWNER', 'payment.online.view'), ('ACCOUNTANT', 'payment.online.view'), ('BRANCH_MANAGER', 'payment.online.view'),
    ('OWNER', 'payment.online.refund'), ('BRANCH_MANAGER', 'payment.online.refund');
