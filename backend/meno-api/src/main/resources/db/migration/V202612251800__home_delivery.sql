-- POS-18 / DLV-01: home delivery orders, riders, status, cash on delivery and the rider's settlement. Stock and tax move
-- when the bill is posted, never here.
create table delivery_rider (
    id         uuid         primary key,
    tenant_id  uuid         not null references tenant (id),
    branch_id  uuid         not null references branch (id),
    name       varchar(100) not null,
    phone      varchar(10)  not null,
    is_active  boolean      not null default true,
    created_at timestamptz  not null,
    created_by uuid,
    updated_at timestamptz  not null,
    updated_by uuid,
    version    bigint       not null default 0,
    constraint ck_delivery_rider_phone check (phone ~ '^[6-9][0-9]{9}$'),
    constraint ck_delivery_rider_name check (length(btrim(name)) > 0),
    constraint uq_delivery_rider_phone unique (tenant_id, branch_id, phone),
    constraint uq_delivery_rider_tenant unique (id, tenant_id)
);

create table delivery_settlement (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    branch_id       uuid          not null references branch (id),
    rider_id        uuid          not null,
    amount          numeric(18,4) not null,
    idempotency_key uuid          not null,
    created_at      timestamptz   not null,
    created_by      uuid,
    constraint fk_delivery_settlement_rider foreign key (rider_id, tenant_id) references delivery_rider (id, tenant_id),
    constraint ck_delivery_settlement_amount check (amount > 0),
    constraint uq_delivery_settlement_key unique (tenant_id, idempotency_key),
    constraint uq_delivery_settlement_tenant unique (id, tenant_id)
);

create table delivery_order (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    branch_id       uuid          not null references branch (id),
    number          bigint        generated always as identity,
    bill_no         varchar(40),
    customer_name   varchar(200)  not null,
    phone           varchar(10)   not null,
    address         varchar(500)  not null,
    amount          numeric(18,4) not null,
    cash_on_delivery boolean      not null,
    status          varchar(10)   not null default 'NEW',
    rider_id        uuid,
    note            varchar(300),
    delivered_at    timestamptz,
    settlement_id   uuid,
    created_at      timestamptz   not null,
    created_by      uuid,
    updated_at      timestamptz   not null,
    updated_by      uuid,
    version         bigint        not null default 0,
    constraint fk_delivery_order_rider foreign key (rider_id, tenant_id) references delivery_rider (id, tenant_id),
    constraint fk_delivery_order_settlement foreign key (settlement_id, tenant_id) references delivery_settlement (id, tenant_id),
    constraint ck_delivery_order_status check (status in ('NEW', 'ASSIGNED', 'OUT', 'DELIVERED', 'FAILED', 'CANCELLED')),
    constraint ck_delivery_order_phone check (phone ~ '^[6-9][0-9]{9}$'),
    constraint ck_delivery_order_amount check (amount >= 0),
    constraint ck_delivery_order_rider check (status not in ('ASSIGNED', 'OUT', 'DELIVERED') or rider_id is not null),
    constraint ck_delivery_order_delivered check ((status = 'DELIVERED') = (delivered_at is not null))
);
create index ix_delivery_order_branch on delivery_order (tenant_id, branch_id, created_at desc);

alter table delivery_rider enable row level security;
create policy tenant_isolation on delivery_rider
    using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table delivery_settlement enable row level security;
create policy tenant_isolation on delivery_settlement
    using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table delivery_order enable row level security;
create policy tenant_isolation on delivery_order
    using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('sales.delivery.view', 'See home delivery orders'),
    ('sales.delivery.manage', 'Take home delivery orders and update them'),
    ('sales.delivery.settle', 'Take cash from riders');
insert into role_permission (role, permission_code)
    select r.code, p.code from (values ('OWNER'), ('BRANCH_MANAGER'), ('BILLING_OPERATOR')) as r (code)
     cross join (values ('sales.delivery.view'), ('sales.delivery.manage')) as p (code);
insert into role_permission (role, permission_code) values
    ('OWNER', 'sales.delivery.settle'),
    ('BRANCH_MANAGER', 'sales.delivery.settle');
