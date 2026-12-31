-- PTY-03: the retailer's trade setup: price level, delivery route and salesman. GSTIN, licences, credit limit and days
-- already exist on the party. ⚠ Levels A/B/C are MASTER_FIELDS.md's words; no rates hang on them until PRC-02.

create table sales_route (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    name        varchar(100)  not null,
    is_active   boolean       not null default true,
    created_at  timestamptz   not null,
    created_by  uuid,
    updated_at  timestamptz   not null,
    updated_by  uuid,
    version     bigint        not null default 0,
    constraint ck_sales_route_name check (name = btrim(name) and char_length(name) >= 1 and name !~ '[[:cntrl:]]')
);
create unique index ux_sales_route_name on sales_route (tenant_id, lower(regexp_replace(btrim(name), '\s+', ' ', 'g')));

insert into lookup_option (list_code, code, label, sort_order) values
    ('rate_level', 'A', 'Level A', 1),
    ('rate_level', 'B', 'Level B', 2),
    ('rate_level', 'C', 'Level C', 3);

create table customer_sales_setup (
    tenant_id   uuid         not null references tenant (id),
    party_id    uuid         not null references party (id),
    rate_level  varchar(10),
    route_id    uuid         references sales_route (id),
    salesman_id uuid         references salesman (id),
    created_at  timestamptz  not null,
    created_by  uuid,
    updated_at  timestamptz  not null,
    updated_by  uuid,
    version     bigint       not null default 0,
    primary key (tenant_id, party_id)
);

alter table sales_route enable row level security;
create policy tenant_isolation on sales_route using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table customer_sales_setup enable row level security;
create policy tenant_isolation on customer_sales_setup using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
