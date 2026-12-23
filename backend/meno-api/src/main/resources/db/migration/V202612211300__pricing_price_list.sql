-- pricing: price lists (PRC-02), a named list of selling rates before GST. A customer group can default to one (PTY-12).
-- Permissions are the builder's choice from the page's roles (OW WM).
create table price_list (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    name        varchar(80)   not null,
    is_active   boolean       not null default true,
    created_at  timestamptz   not null,
    created_by  uuid,
    updated_at  timestamptz   not null,
    updated_by  uuid,
    version     bigint        not null default 0,
    constraint ck_price_list_name check (name = btrim(name) and char_length(name) >= 1 and name !~ '[[:cntrl:]]'),
    constraint uq_price_list_tenant_id unique (id, tenant_id)
);
create unique index ux_price_list_name on price_list (tenant_id, lower(name));
alter table price_list enable row level security;
create policy tenant_isolation on price_list using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

create table price_list_item (
    price_list_id  uuid           not null,
    tenant_id      uuid           not null references tenant (id),
    item_id        uuid           not null,
    rate           numeric(18,4)  not null,
    created_at     timestamptz    not null,
    created_by     uuid,
    updated_at     timestamptz    not null,
    updated_by     uuid,
    version        bigint         not null default 0,
    primary key (price_list_id, item_id),
    constraint fk_price_list_item_list foreign key (price_list_id, tenant_id) references price_list (id, tenant_id),
    constraint fk_price_list_item_item foreign key (item_id, tenant_id) references item (id, tenant_id),
    constraint ck_price_list_item_rate check (rate > 0 and rate < 10000000000)
);
create index ix_price_list_item_tenant on price_list_item (tenant_id, item_id);
alter table price_list_item enable row level security;
create policy tenant_isolation on price_list_item using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('pricing.pricelist.view', 'See price lists'),
    ('pricing.pricelist.manage', 'Add and change price lists and their rates');

insert into role_permission (role, permission_code) values
    ('OWNER', 'pricing.pricelist.view'), ('OWNER', 'pricing.pricelist.manage'),
    ('BRANCH_MANAGER', 'pricing.pricelist.view'), ('BRANCH_MANAGER', 'pricing.pricelist.manage'),
    ('ACCOUNTANT', 'pricing.pricelist.view');
