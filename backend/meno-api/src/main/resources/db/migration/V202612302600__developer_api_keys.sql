-- API keys (ADM-12, INT-05, INT-16, /admin/api-keys): what an outside program may open, the keys of each business, and how much they are used.
-- A key belongs to the person who made it: it sees the branches that person sees and stops when that person is deactivated.

-- ---------- what a key can be allowed (MENO's own list, the same for every business) ----------
create table api_scope (
    code           varchar(40)   primary key,
    sort_order     integer       not null unique,
    label          varchar(80)   not null,
    description    varchar(300)  not null,
    permissions    text[]        not null,
    writes         boolean       not null,
    personal_data  boolean       not null,
    constraint ck_api_scope_code check (code ~ '^[a-z]+\.(read|write)$'),
    constraint ck_api_scope_permissions check (cardinality(permissions) >= 1)
);
-- path: * stands for one segment. Nothing outside this list opens for a key, whatever its permissions.
create table api_scope_endpoint (
    scope_code  varchar(40)   not null references api_scope (code),
    sort_order  integer       not null,
    method      varchar(6)    not null,
    path        varchar(150)  not null,
    summary     varchar(200)  not null,
    primary key (scope_code, method, path),
    constraint ck_api_scope_endpoint_method check (method in ('GET', 'POST', 'PUT', 'DELETE')),
    constraint ck_api_scope_endpoint_path check (path ~ '^/api/v1/[a-z0-9/*-]+$')
);

insert into api_scope (code, sort_order, label, description, permissions, writes, personal_data) values
    ('items.read', 10, 'Read medicines', 'Names, packs, barcodes, manufacturers and tax rates.', array['catalog.item.view'], false, false),
    ('items.write', 20, 'Add and change medicines', 'Create and edit medicines and barcodes, one by one or in bulk. Bulk changes wait for approval in MENO.', array['catalog.item.view', 'catalog.item.manage', 'catalog.bulk.update'], true, false),
    ('prices.read', 30, 'Read price lists', 'Price lists and the prices in them.', array['pricing.pricelist.view'], false, false),
    ('stock.read', 40, 'Read stock', 'Stock on hand by medicine and batch, with expiry.', array['inventory.stock.view'], false, false),
    ('customers.read', 50, 'Read customers', 'Names, phone numbers, addresses and GST numbers.', array['party.customer.view'], false, true),
    ('customers.write', 60, 'Add and change customers', 'Create customers and change their contact details.', array['party.customer.view', 'party.customer.create'], true, true),
    ('suppliers.read', 70, 'Read suppliers', 'Names, contacts and GST numbers.', array['party.supplier.view'], false, true),
    ('orders.read', 80, 'Read sales orders', 'Orders, their lines and their status.', array['sales.order.view'], false, true),
    ('orders.write', 90, 'Place sales orders', 'Create, confirm and cancel sales orders. Bills are still made in MENO.', array['sales.order.view', 'sales.order.manage'], true, true),
    ('invoices.read', 100, 'Read sales bills', 'Bills and credit notes with their lines and tax. A bill can show what a person buys.', array['sales.invoice.view', 'returns.creditnote.view'], false, true),
    ('purchases.read', 110, 'Read purchase bills', 'Purchase bills with their lines and tax.', array['purchase.invoice.view'], false, false);

insert into api_scope_endpoint (scope_code, sort_order, method, path, summary) values
    ('items.read', 10, 'GET', '/api/v1/items', 'List medicines, one page at a time'),
    ('items.read', 20, 'GET', '/api/v1/items/search', 'Search medicines by name, salt or barcode'),
    ('items.read', 30, 'GET', '/api/v1/items/*', 'One medicine'),
    ('items.read', 40, 'GET', '/api/v1/items/*/barcodes', 'Barcodes of a medicine'),
    ('items.write', 10, 'GET', '/api/v1/items/add-options', 'Choices for the fields of a new medicine'),
    ('items.write', 20, 'POST', '/api/v1/items', 'Add a medicine'),
    ('items.write', 30, 'GET', '/api/v1/items/*', 'One medicine, with the version needed to change it'),
    ('items.write', 40, 'PUT', '/api/v1/items/*', 'Change a medicine'),
    ('items.write', 50, 'POST', '/api/v1/items/*/barcodes', 'Add a barcode'),
    ('items.write', 60, 'POST', '/api/v1/bulk-updates/preview', 'See what a bulk change would touch'),
    ('items.write', 70, 'POST', '/api/v1/bulk-updates', 'Ask for a bulk change; someone approves it in MENO'),
    ('items.write', 80, 'GET', '/api/v1/bulk-updates/*', 'Status of a bulk change'),
    ('prices.read', 10, 'GET', '/api/v1/price-lists', 'List price lists'),
    ('prices.read', 20, 'GET', '/api/v1/price-lists/*/items', 'Prices in a list'),
    ('stock.read', 10, 'GET', '/api/v1/stock', 'Stock on hand by medicine'),
    ('stock.read', 20, 'GET', '/api/v1/stock/batches', 'Stock on hand by batch'),
    ('stock.read', 30, 'GET', '/api/v1/stock/items/*/batches', 'Batches of one medicine'),
    ('stock.read', 40, 'GET', '/api/v1/stock/branches', 'Branches with stock'),
    ('customers.read', 10, 'GET', '/api/v1/customers', 'List customers, one page at a time'),
    ('customers.read', 20, 'GET', '/api/v1/customers/*', 'One customer'),
    ('customers.write', 10, 'POST', '/api/v1/customers', 'Add a customer'),
    ('customers.write', 20, 'GET', '/api/v1/customers/*', 'One customer, with the version needed to change it'),
    ('customers.write', 30, 'PUT', '/api/v1/customers/*/contact', 'Change contact details'),
    ('suppliers.read', 10, 'GET', '/api/v1/suppliers', 'List suppliers, one page at a time'),
    ('suppliers.read', 20, 'GET', '/api/v1/suppliers/*', 'One supplier'),
    ('orders.read', 10, 'GET', '/api/v1/sales-orders', 'List sales orders'),
    ('orders.read', 20, 'GET', '/api/v1/sales-orders/*', 'One sales order'),
    ('orders.write', 10, 'GET', '/api/v1/sales-orders/options', 'Choices for the fields of a new order'),
    ('orders.write', 20, 'POST', '/api/v1/sales-orders', 'Place an order (send an Idempotency-Key)'),
    ('orders.write', 30, 'GET', '/api/v1/sales-orders/*', 'One sales order'),
    ('orders.write', 40, 'POST', '/api/v1/sales-orders/*/confirm', 'Confirm an order'),
    ('orders.write', 50, 'POST', '/api/v1/sales-orders/*/cancel', 'Cancel an order'),
    ('invoices.read', 10, 'GET', '/api/v1/sales/invoices', 'List sales bills'),
    ('invoices.read', 20, 'GET', '/api/v1/sales/invoices/*', 'One sales bill'),
    ('invoices.read', 30, 'GET', '/api/v1/sales-credit-notes', 'List credit notes'),
    ('invoices.read', 40, 'GET', '/api/v1/sales-credit-notes/*', 'One credit note'),
    ('purchases.read', 10, 'GET', '/api/v1/purchase-invoices', 'List purchase bills'),
    ('purchases.read', 20, 'GET', '/api/v1/purchase-invoices/*', 'One purchase bill');

-- ---------- keys ----------
create table api_client (
    id                    uuid          primary key,
    tenant_id             uuid          not null references tenant (id),
    name                  varchar(80)   not null,
    client_id             varchar(40)   not null unique,
    secret_hash           char(64)      not null,
    secret_hint           char(4)       not null,
    previous_secret_hash  char(64),
    previous_valid_until  timestamptz,
    scopes                text[]        not null,
    requests_per_minute   integer       not null,
    allowed_ips           text[]        not null default '{}',
    expires_on            date,
    owner_id              uuid          not null references app_user (id),
    last_used_at          timestamptz,
    revoked_at            timestamptz,
    revoked_by            uuid,
    created_at            timestamptz   not null,
    created_by            uuid          not null,
    updated_at            timestamptz   not null,
    updated_by            uuid          not null,
    version               bigint        not null default 0,
    constraint uq_api_client_tenant unique (tenant_id, id),
    constraint ck_api_client_name check (length(btrim(name)) > 0),
    constraint ck_api_client_scopes check (cardinality(scopes) >= 1),
    constraint ck_api_client_rate check (requests_per_minute >= 1),
    constraint ck_api_client_previous check ((previous_secret_hash is null) = (previous_valid_until is null))
);
create unique index ux_api_client_name on api_client (tenant_id, lower(name)) where revoked_at is null;
create index ix_api_client_tenant on api_client (tenant_id, created_at desc);

create table api_client_usage (
    tenant_id  uuid     not null references tenant (id),
    client_id  uuid     not null,
    day        date     not null,
    calls      bigint   not null default 0,
    refused    bigint   not null default 0,
    failed     bigint   not null default 0,
    primary key (tenant_id, client_id, day),
    constraint fk_api_client_usage_client foreign key (tenant_id, client_id) references api_client (tenant_id, id),
    constraint ck_api_client_usage check (calls >= 0 and refused >= 0 and failed >= 0 and refused + failed <= calls)
);

alter table api_client enable row level security;
create policy tenant_isolation on api_client using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table api_client_usage enable row level security;
create policy tenant_isolation on api_client_usage using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- ---------- permissions ----------
insert into permission_module (code, label, sort_order)
    select 'developer', 'API and integrations', coalesce(max(sort_order), 0) + 1 from permission_module;
insert into permission (code, description) values
    ('developer.key.view', 'See API keys and how much they are used'),
    ('developer.key.manage', 'Make, change, renew and revoke API keys');
insert into role_permission (role, permission_code) values
    ('OWNER', 'developer.key.view'),
    ('OWNER', 'developer.key.manage');
