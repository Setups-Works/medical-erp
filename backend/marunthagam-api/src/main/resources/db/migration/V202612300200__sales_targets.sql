-- Sales targets and incentives (WHS-22, /wholesale/targets): what a salesman, an area, a company or a medicine should sell
-- between two dates, and the incentive slabs the salesman earns on it. Achievement is never stored: it is read from posted
-- wholesale invoices less posted returns, so it always agrees with the documents.
alter table salesman add constraint uq_salesman_tenant_id unique (id, tenant_id);

create table sales_target (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    scope           varchar(10)   not null,
    -- who the target is for; needed for a SALESMAN target, optional on the others
    salesman_id     uuid,
    area            varchar(100),
    manufacturer_id uuid,
    item_id         uuid,
    -- null = all branches
    branch_id       uuid,
    measure         varchar(5)    not null,
    target          numeric(18,4) not null,
    period_from     date          not null,
    period_to       date          not null,
    -- null = no incentive on this target
    incentive_type  varchar(12),
    notes           varchar(200),
    created_at      timestamptz   not null,
    created_by      uuid,
    updated_at      timestamptz   not null,
    updated_by      uuid,
    version         bigint        not null default 0,
    constraint fk_sales_target_salesman foreign key (salesman_id, tenant_id) references salesman (id, tenant_id),
    constraint fk_sales_target_manufacturer foreign key (manufacturer_id, tenant_id) references manufacturer (id, tenant_id),
    constraint fk_sales_target_item foreign key (item_id, tenant_id) references item (id, tenant_id),
    constraint fk_sales_target_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint ck_sales_target_scope check (scope in ('SALESMAN', 'AREA', 'COMPANY', 'PRODUCT')),
    constraint ck_sales_target_subject check ((scope <> 'SALESMAN' or salesman_id is not null)
        and (scope = 'AREA') = (area is not null)
        and (scope = 'COMPANY') = (manufacturer_id is not null)
        and (scope = 'PRODUCT') = (item_id is not null)),
    constraint ck_sales_target_area check (area is null or (area = btrim(area) and length(area) >= 1 and area !~ '[[:cntrl:]]')),
    constraint ck_sales_target_measure check (measure = 'VALUE' or (measure = 'QTY' and scope = 'PRODUCT')),
    constraint ck_sales_target_target check (target > 0 and target < 10000000000),
    constraint ck_sales_target_period check (period_to >= period_from),
    constraint ck_sales_target_incentive check (incentive_type is null or (salesman_id is not null
        and (incentive_type in ('PERCENT_ALL', 'FIXED') or (incentive_type = 'PERCENT_BAND' and measure = 'VALUE')))),
    constraint ck_sales_target_notes check (notes is null or length(btrim(notes)) between 1 and 200),
    constraint uq_sales_target_salesman unique (id, tenant_id, salesman_id)
);
-- The same target twice would pay its incentive twice.
create unique index ux_sales_target_same on sales_target (tenant_id, scope, salesman_id, lower(area), manufacturer_id, item_id,
    branch_id, measure, period_from, period_to) nulls not distinct;
create index ix_sales_target_period on sales_target (tenant_id, period_from, period_to);

create table sales_target_slab (
    tenant_id    uuid          not null references tenant (id),
    target_id    uuid          not null,
    -- repeated from the target so that the foreign key allows slabs only where there is a salesman to pay
    salesman_id  uuid          not null,
    from_percent numeric(6,2)  not null,
    -- a percent of sales, or an amount for FIXED
    reward       numeric(18,4) not null,
    primary key (tenant_id, target_id, from_percent),
    constraint fk_sales_target_slab_target foreign key (target_id, tenant_id, salesman_id)
        references sales_target (id, tenant_id, salesman_id) on delete cascade,
    constraint ck_sales_target_slab_from check (from_percent > 0 and from_percent <= 1000),
    constraint ck_sales_target_slab_reward check (reward > 0 and reward < 10000000000)
);

alter table sales_target enable row level security;
create policy tenant_isolation on sales_target using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table sales_target_slab enable row level security;
create policy tenant_isolation on sales_target_slab using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('sales.target.view', 'See sales targets, achievement, incentives and the leaderboard'),
    ('sales.target.manage', 'Set, change and remove sales targets and incentive slabs');
insert into role_permission (role, permission_code) values
    ('OWNER', 'sales.target.view'), ('OWNER', 'sales.target.manage'),
    ('BRANCH_MANAGER', 'sales.target.view'), ('BRANCH_MANAGER', 'sales.target.manage');
