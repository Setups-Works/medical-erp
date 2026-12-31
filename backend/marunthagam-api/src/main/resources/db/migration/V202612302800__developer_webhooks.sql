-- Webhooks (ADM-12, INT-05, /admin/webhooks): MENO tells another program when something happens. A message carries ids only, never names or amounts;
-- the program reads the record with its API key.

create table webhook_event_type (
    code         varchar(40)   primary key,
    sort_order   integer       not null unique,
    label        varchar(80)   not null,
    description  varchar(200)  not null,
    path         varchar(150)  not null,
    constraint ck_webhook_event_type_code check (code ~ '^[a-z_]+\.[a-z_]+$'),
    constraint ck_webhook_event_type_path check (path ~ '^/api/v1/[a-z0-9/{}-]+$')
);
insert into webhook_event_type (code, sort_order, label, description, path) values
    ('bill.posted', 10, 'A sales bill was saved', 'Counter bills and back-office invoices.', '/api/v1/sales/invoices/{id}'),
    ('order.confirmed', 20, 'A sales order was confirmed', 'The stock is now reserved for it.', '/api/v1/sales-orders/{id}'),
    ('order.cancelled', 30, 'A sales order was cancelled', 'It will not be supplied.', '/api/v1/sales-orders/{id}'),
    ('purchase.posted', 60, 'A purchase bill was posted', 'The goods are now in stock.', '/api/v1/purchase-invoices/{id}'),
    ('purchase.reversed', 70, 'A purchase bill was reversed', 'Its goods left the stock again.', '/api/v1/purchase-invoices/{id}'),
    ('payment.received', 80, 'A customer paid', 'A receipt was recorded.', '/api/v1/customer-receipts/{id}'),
    ('payment.reversed', 90, 'A customer payment was reversed', 'The receipt no longer counts.', '/api/v1/customer-receipts/{id}');

create table webhook_endpoint (
    id                uuid          primary key,
    tenant_id         uuid          not null references tenant (id),
    name              varchar(80)   not null,
    url               varchar(500)  not null,
    events            text[]        not null,
    enabled           boolean       not null default true,
    stopped_reason    varchar(200),
    failures          integer       not null default 0,
    secret_cipher     bytea         not null,
    secret_nonce      bytea         not null,
    wrapped_data_key  bytea         not null,
    wrapping_key_id   varchar(120)  not null,
    secret_hint       char(4)       not null,
    created_at        timestamptz   not null,
    created_by        uuid          not null,
    updated_at        timestamptz   not null,
    updated_by        uuid          not null,
    version           bigint        not null default 0,
    constraint uq_webhook_endpoint_tenant unique (tenant_id, id),
    constraint ck_webhook_endpoint_name check (length(btrim(name)) > 0),
    constraint ck_webhook_endpoint_url check (url ~* '^https?://'),
    constraint ck_webhook_endpoint_events check (cardinality(events) >= 1),
    constraint ck_webhook_endpoint_failures check (failures >= 0)
);
create unique index ux_webhook_endpoint_name on webhook_endpoint (tenant_id, lower(name));

create table webhook_delivery (
    id               uuid          primary key,
    tenant_id        uuid          not null references tenant (id),
    endpoint_id      uuid          not null,
    event_type       varchar(40)   not null,
    record_id        uuid,
    status           varchar(10)   not null default 'WAITING',
    attempts         integer       not null default 0,
    next_attempt_at  timestamptz   not null,
    last_attempt_at  timestamptz,
    answer_status    integer,
    problem          varchar(200),
    occurred_at      timestamptz   not null,
    constraint fk_webhook_delivery_endpoint foreign key (tenant_id, endpoint_id) references webhook_endpoint (tenant_id, id) on delete cascade,
    constraint ck_webhook_delivery_status check (status in ('WAITING', 'DELIVERED', 'FAILED')),
    constraint ck_webhook_delivery_attempts check (attempts >= 0)
);
create index ix_webhook_delivery_due on webhook_delivery (next_attempt_at) where status = 'WAITING';
create index ix_webhook_delivery_endpoint on webhook_delivery (tenant_id, endpoint_id, occurred_at desc, id desc);

alter table webhook_endpoint enable row level security;
create policy tenant_isolation on webhook_endpoint using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table webhook_delivery enable row level security;
create policy tenant_isolation on webhook_delivery using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('developer.webhook.view', 'See webhooks and what they sent'),
    ('developer.webhook.manage', 'Add, change, test and remove webhooks');
insert into role_permission (role, permission_code) values
    ('OWNER', 'developer.webhook.view'),
    ('OWNER', 'developer.webhook.manage');

-- A key can now read the receipt a payment message points to.
insert into api_scope (code, sort_order, label, description, permissions, writes, personal_data) values
    ('payments.read', 120, 'Read customer payments', 'Receipts and the bills they pay.', array['payment.customer.view'], false, true);
insert into api_scope_endpoint (scope_code, sort_order, method, path, summary) values
    ('payments.read', 10, 'GET', '/api/v1/customer-receipts', 'List customer receipts'),
    ('payments.read', 20, 'GET', '/api/v1/customer-receipts/*', 'One receipt');
