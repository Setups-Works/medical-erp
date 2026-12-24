-- Developer portal (INT-16, ADM-12, /developers): a write by an API key can carry an Idempotency-Key. The first answer is kept for a day and given
-- again when the same call is repeated, so a lost connection never makes a second medicine or order.
create table api_client_request (
    tenant_id        uuid          not null references tenant (id),
    client_id        uuid          not null,
    idempotency_key  varchar(100)  not null,
    call             varchar(300)  not null,
    body_hash        char(64)      not null,
    answer_status    integer,
    content_type     varchar(100),
    etag             varchar(100),
    location         varchar(500),
    answer           bytea,
    created_at       timestamptz   not null,
    primary key (tenant_id, client_id, idempotency_key),
    constraint fk_api_client_request_client foreign key (tenant_id, client_id) references api_client (tenant_id, id),
    constraint ck_api_client_request_key check (length(idempotency_key) >= 8),
    constraint ck_api_client_request_status check (answer_status is null or answer_status between 200 and 299)
);
create index ix_api_client_request_created on api_client_request (created_at);
alter table api_client_request enable row level security;
create policy tenant_isolation on api_client_request using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- The portal lists the messages of all webhooks together.
create index ix_webhook_delivery_tenant on webhook_delivery (tenant_id, occurred_at desc, id desc);
