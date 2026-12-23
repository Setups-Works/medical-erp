-- purchase (CRM): notify when available (CRM-11, /crm/stock-requests). A customer asks for a medicine that is out of stock; the request feeds the short book; when stock arrives
-- the customer is told by WhatsApp (if they agreed) or SMS, and the request moves to NOTIFIED; the counter then marks it FULFILLED when the customer collects it, or CANCELLED.
-- Stock is never held for the customer (that is a reservation, INV-17). ⚠ The rules are the builder's (RESEARCHED_ANSWERS.md, confidence C).
create table stock_request (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    branch_id       uuid          not null,
    customer_id     uuid          not null,
    item_id         uuid          not null,
    item_name       varchar(200)  not null,
    qty             numeric(14,3) not null,
    note            varchar(200),
    status          varchar(10)   not null default 'OPEN',
    short_book_fed  boolean       not null default false,
    notified_at     timestamptz,
    notify_channel  varchar(10),
    notify_status   varchar(10),
    closed_at       timestamptz,
    close_reason    varchar(200),
    created_at      timestamptz   not null,
    created_by      uuid,
    updated_at      timestamptz   not null,
    updated_by      uuid,
    version         bigint        not null default 0,
    constraint fk_stock_request_branch foreign key (branch_id) references branch (id),
    constraint fk_stock_request_customer foreign key (customer_id, tenant_id) references party (id, tenant_id),
    constraint fk_stock_request_item foreign key (item_id, tenant_id) references item (id, tenant_id),
    constraint ck_stock_request_qty check (qty > 0 and qty < 10000000),
    constraint ck_stock_request_status check (status in ('OPEN', 'NOTIFIED', 'FULFILLED', 'CANCELLED')),
    constraint ck_stock_request_channel check (notify_channel is null or notify_channel in ('WHATSAPP', 'SMS', 'NONE')),
    constraint ck_stock_request_notify_status check (notify_status is null or notify_status in ('SENT', 'FAILED', 'NOT_SENT')),
    constraint ck_stock_request_note check (note is null or (note = btrim(note) and char_length(note) between 1 and 200)),
    constraint ck_stock_request_notified check (status <> 'NOTIFIED' or notified_at is not null),
    constraint ck_stock_request_close check ((status = 'CANCELLED') = (close_reason is not null))
);
-- One waiting request per customer, medicine and branch.
create unique index ux_stock_request_open on stock_request (tenant_id, branch_id, customer_id, item_id) where status = 'OPEN';
create index ix_stock_request_list on stock_request (tenant_id, status, created_at desc, id desc);
create index ix_stock_request_customer on stock_request (tenant_id, customer_id);
alter table stock_request enable row level security;
create policy tenant_isolation on stock_request using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('crm.stockrequest.view', 'See customers waiting for out-of-stock medicines'),
    ('crm.stockrequest.manage', 'Record a customer''s request for a medicine, check for arrivals, mark collected or cancel');
insert into role_permission (role, permission_code) values
    ('OWNER', 'crm.stockrequest.view'), ('OWNER', 'crm.stockrequest.manage'),
    ('BRANCH_MANAGER', 'crm.stockrequest.view'), ('BRANCH_MANAGER', 'crm.stockrequest.manage'),
    ('PHARMACIST', 'crm.stockrequest.view'), ('PHARMACIST', 'crm.stockrequest.manage'),
    ('BILLING_OPERATOR', 'crm.stockrequest.view'), ('BILLING_OPERATOR', 'crm.stockrequest.manage');
