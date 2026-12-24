-- fieldsales: a salesman's visits to their retailers and the orders taken there (MOB-02, /wholesale/salesman-orders).
-- Routes, visit days, the salesman master and each customer's salesman belong to sales; an order is a sales_order.

-- Which login works as which salesman. One person is one salesman.
create table salesman_login (
    tenant_id   uuid        not null references tenant (id),
    salesman_id uuid        not null references salesman (id),
    user_id     uuid        not null references app_user (id),
    created_at  timestamptz not null,
    created_by  uuid,
    updated_at  timestamptz not null,
    updated_by  uuid,
    version     bigint      not null default 0,
    primary key (tenant_id, salesman_id),
    constraint uq_salesman_login_user unique (tenant_id, user_id)
);
alter table salesman_login enable row level security;
create policy tenant_isolation on salesman_login using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- The id is made on the phone, so a visit saved without a connection and sent twice is stored once.
create table field_visit (
    id             uuid        primary key,
    tenant_id      uuid        not null references tenant (id),
    salesman_id    uuid        not null references salesman (id),
    customer_id    uuid        not null,
    visited_at     timestamptz not null,
    visit_date     date        not null,
    outcome        varchar(20) not null,
    notes          varchar(300),
    taken_offline  boolean     not null default false,
    sales_order_id uuid,
    created_at     timestamptz not null,
    created_by     uuid,
    updated_at     timestamptz not null,
    updated_by     uuid,
    version        bigint      not null default 0,
    constraint fk_field_visit_customer foreign key (customer_id, tenant_id) references party (id, tenant_id),
    constraint fk_field_visit_order foreign key (sales_order_id, tenant_id) references sales_order (id, tenant_id),
    constraint uq_field_visit_order unique (sales_order_id),
    constraint ck_field_visit_outcome check (outcome ~ '^[A-Z_]{1,20}$'),
    constraint ck_field_visit_order check ((outcome = 'ORDER') = (sales_order_id is not null)),
    constraint ck_field_visit_date check (visit_date = (visited_at at time zone 'Asia/Kolkata')::date),
    constraint ck_field_visit_notes check (notes is null or length(btrim(notes)) between 1 and 300)
);
create index ix_field_visit_salesman on field_visit (tenant_id, salesman_id, visit_date desc);
create index ix_field_visit_date on field_visit (tenant_id, visit_date desc, visited_at desc);
create index ix_field_visit_customer on field_visit (tenant_id, customer_id);
alter table field_visit enable row level security;
create policy tenant_isolation on field_visit using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- How a visit without an order ended. ORDER is set by the order itself, so it is not a choice.
insert into lookup_option (list_code, code, label, sort_order) values
    ('visit_outcome', 'NO_ORDER',   'No order today', 1),
    ('visit_outcome', 'SHOP_SHUT',  'Shop was shut', 2),
    ('visit_outcome', 'NOT_MET',    'Buyer wasn''t there', 3),
    ('visit_outcome', 'PAYMENT_DUE', 'Payment to settle first', 4);

insert into permission_module (code, label, sort_order) values ('fieldsales', 'Field sales', 10);
insert into permission (code, description) values
    ('fieldsales.visit.manage', 'Work as the salesman linked to the login: visit own customers and take their orders'),
    ('fieldsales.team.view', 'See the visits and orders of every salesman'),
    ('fieldsales.team.manage', 'Choose which login works as which salesman');

-- The sales representative of ROLES_AND_DASHBOARDS.md: own customers, own visits, own orders and nothing else.
insert into role (code, label, invitable, sort_order) values
    ('SALES_REP', 'Sales representative', true, (select coalesce(max(sort_order), 0) + 1 from role));
insert into role_permission (role, permission_code) values
    ('SALES_REP', 'fieldsales.visit.manage'),
    ('OWNER', 'fieldsales.visit.manage'), ('OWNER', 'fieldsales.team.view'), ('OWNER', 'fieldsales.team.manage'),
    ('BRANCH_MANAGER', 'fieldsales.visit.manage'), ('BRANCH_MANAGER', 'fieldsales.team.view');
insert into dashboard_landing (sort_order, permission_code, route) values (50, 'fieldsales.visit.manage', '/wholesale/salesman-orders');
