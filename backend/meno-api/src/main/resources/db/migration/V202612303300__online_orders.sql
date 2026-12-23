-- OMN-02, OMN-03, OMN-04, INT-06 (/orders/online): orders that arrive from the business's own order page, WhatsApp,
-- marketplaces and e-commerce. Nothing here changes stock or posts money: accepting an order makes a held (draft) bill
-- that the counter bills as usual. Online sale of medicines is not settled in law (R-22), so every channel is off until
-- the business switches it on and says it has checked its own position.

insert into lookup_option (list_code, code, label, sort_order) values
    ('order_channel', 'CUSTOMER_APP', 'Own order page', 1),
    ('order_channel', 'WHATSAPP', 'WhatsApp', 2),
    ('order_channel', 'ONDC', 'ONDC', 3),
    ('order_channel', 'AMAZON', 'Amazon', 4),
    ('order_channel', 'FLIPKART', 'Flipkart', 5),
    ('order_channel', 'ECOMMERCE', 'Online shop', 6);

create table online_channel (
    tenant_id          uuid          not null references tenant (id),
    code               varchar(30)   not null,
    code_list          varchar(30)   not null default 'order_channel',
    enabled            boolean       not null default false,
    branch_id          uuid          not null,
    shop_key           varchar(40),
    rx_always          boolean       not null default true,
    stock_feed_url     varchar(500),
    auth_header        varchar(60),
    secret_cipher      bytea,
    secret_nonce       bytea,
    wrapped_data_key   bytea,
    wrapping_key_id    varchar(100),
    last_push_at       timestamptz,
    last_error         varchar(300),
    rules_confirmed_by uuid,
    rules_confirmed_at timestamptz,
    updated_at         timestamptz   not null,
    updated_by         uuid,
    version            bigint        not null default 0,
    primary key (tenant_id, code),
    constraint fk_online_channel_code foreign key (code_list, code) references lookup_option (list_code, code),
    constraint fk_online_channel_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint ck_online_channel_enabled check (not enabled or rules_confirmed_at is not null),
    constraint ck_online_channel_url check (stock_feed_url is null or stock_feed_url ~ '^https?://[^[:space:]]+$'),
    constraint ck_online_channel_header check (auth_header is null or auth_header ~ '^[A-Za-z][A-Za-z0-9-]*$')
);
create unique index ux_online_channel_shop_key on online_channel (shop_key);

create table online_channel_item (
    tenant_id     uuid         not null references tenant (id),
    channel       varchar(30)  not null,
    item_id       uuid         not null,
    external_sku  varchar(80)  not null,
    created_at    timestamptz  not null,
    created_by    uuid,
    primary key (tenant_id, channel, item_id),
    constraint fk_online_channel_item_item foreign key (item_id, tenant_id) references item (id, tenant_id),
    constraint uq_online_channel_item_sku unique (tenant_id, channel, external_sku),
    constraint ck_online_channel_item_sku check (external_sku = btrim(external_sku) and length(external_sku) >= 1 and external_sku !~ '[[:cntrl:]]')
);

create table online_order (
    id                uuid          primary key,
    tenant_id         uuid          not null references tenant (id),
    branch_id         uuid          not null,
    channel           varchar(30)   not null,
    channel_list      varchar(30)   not null default 'order_channel',
    external_ref      varchar(120)  not null,
    status            varchar(12)   not null default 'NEW',
    details_cipher    bytea         not null,
    details_nonce     bytea         not null,
    wrapped_data_key  bytea         not null,
    wrapping_key_id   varchar(100)  not null,
    phone_hash        varchar(64),
    prescription_file_id uuid,
    media_id          varchar(200),
    held_bill_id      uuid,
    reject_reason     varchar(200),
    received_at       timestamptz   not null,
    updated_at        timestamptz   not null,
    updated_by        uuid,
    version           bigint        not null default 0,
    constraint fk_online_order_channel foreign key (channel_list, channel) references lookup_option (list_code, code),
    constraint fk_online_order_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint uq_online_order_ref unique (tenant_id, channel, external_ref),
    constraint uq_online_order_tenant unique (id, tenant_id),
    constraint ck_online_order_status check (status in ('NEW', 'ACCEPTED', 'READY', 'DISPATCHED', 'COMPLETED', 'REJECTED', 'CANCELLED')),
    constraint ck_online_order_reason check ((status = 'REJECTED') = (reject_reason is not null))
);
create index ix_online_order_list on online_order (tenant_id, status, received_at desc);

create table online_order_line (
    tenant_id  uuid           not null references tenant (id),
    order_id   uuid           not null,
    line_no    integer        not null,
    item_text  varchar(200)   not null,
    item_id    uuid,
    qty        numeric(14,4),
    primary key (tenant_id, order_id, line_no),
    constraint fk_online_order_line_order foreign key (order_id, tenant_id) references online_order (id, tenant_id),
    constraint fk_online_order_line_item foreign key (item_id, tenant_id) references item (id, tenant_id),
    constraint ck_online_order_line_qty check (qty is null or (qty > 0 and qty <= 100000)),
    constraint ck_online_order_line_text check (length(btrim(item_text)) >= 1)
);
alter table online_channel enable row level security;
create policy tenant_isolation on online_channel using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table online_channel_item enable row level security;
create policy tenant_isolation on online_channel_item using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table online_order enable row level security;
create policy tenant_isolation on online_order using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table online_order_line enable row level security;
create policy tenant_isolation on online_order_line using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('online.order.view', 'See online orders'),
    ('online.order.manage', 'Accept, reject and move online orders'),
    ('online.channel.manage', 'Switch online order channels on and connect them');
insert into role_permission (role, permission_code)
    select r, p from unnest(array['OWNER', 'BRANCH_MANAGER', 'PHARMACIST']) r, unnest(array['online.order.view', 'online.order.manage']) p;
insert into role_permission (role, permission_code) values ('OWNER', 'online.channel.manage');

insert into api_scope (code, sort_order, label, description, permissions, writes, personal_data) values
    ('onlineorders.write', 240, 'Send online orders', 'A marketplace connector or online shop sends orders in.', array['online.order.manage'], true, true),
    ('onlineorders.read', 250, 'Follow online orders and stock', 'The status of orders sent in, and what is available for the channel.', array['online.order.view'], false, false);
insert into api_scope_endpoint (scope_code, sort_order, method, path, summary) values
    ('onlineorders.write', 10, 'POST', '/api/v1/online-orders/intake', 'Send an order'),
    ('onlineorders.read', 10, 'GET', '/api/v1/online-orders/intake/*', 'The status of an order you sent'),
    ('onlineorders.read', 20, 'GET', '/api/v1/online-orders/stock-feed', 'Available quantity of the items listed for a channel');
