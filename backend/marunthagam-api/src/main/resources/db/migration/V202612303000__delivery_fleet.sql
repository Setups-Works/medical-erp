-- Fleet and riders (DLV-03, /delivery/fleet): vehicles, shifts, delivery areas with their charge, and the history behind rider performance.
create table delivery_vehicle_kind (
    code       varchar(20) primary key,
    sort_order integer     not null unique,
    label      varchar(40) not null
);
insert into delivery_vehicle_kind (code, sort_order, label) values
    ('SCOOTER', 10, 'Scooter or motorcycle'), ('ELECTRIC', 20, 'Electric two-wheeler'), ('CYCLE', 30, 'Bicycle'),
    ('THREE_WHEELER', 40, 'Three-wheeler'), ('VAN', 50, 'Car or van');

create table delivery_vehicle (
    id               uuid         primary key,
    tenant_id        uuid         not null references tenant (id),
    branch_id        uuid         not null references branch (id),
    name             varchar(60)  not null,
    kind             varchar(20)  not null references delivery_vehicle_kind (code),
    registration_no  varchar(15),
    insurance_until  date,
    pollution_until  date,
    is_active        boolean      not null default true,
    created_at       timestamptz  not null,
    created_by       uuid,
    updated_at       timestamptz  not null,
    updated_by       uuid,
    version          bigint       not null default 0,
    constraint uq_delivery_vehicle_tenant unique (id, tenant_id),
    constraint ck_delivery_vehicle_name check (length(btrim(name)) > 0),
    constraint ck_delivery_vehicle_registration check (registration_no ~ '^[A-Z0-9]{4,15}$')
);
create unique index ux_delivery_vehicle_name on delivery_vehicle (tenant_id, branch_id, lower(name));
create unique index ux_delivery_vehicle_registration on delivery_vehicle (tenant_id, registration_no) where registration_no is not null;

-- days: 1 Monday to 7 Sunday. A shift that ends before it starts runs past midnight.
create table delivery_shift (
    id          uuid         primary key,
    tenant_id   uuid         not null references tenant (id),
    branch_id   uuid         not null references branch (id),
    name        varchar(60)  not null,
    starts_at   time         not null,
    ends_at     time         not null,
    days        integer[]    not null,
    is_active   boolean      not null default true,
    created_at  timestamptz  not null,
    created_by  uuid,
    updated_at  timestamptz  not null,
    updated_by  uuid,
    version     bigint       not null default 0,
    constraint uq_delivery_shift_tenant unique (id, tenant_id),
    constraint ck_delivery_shift_name check (length(btrim(name)) > 0),
    constraint ck_delivery_shift_times check (starts_at <> ends_at),
    constraint ck_delivery_shift_days check (cardinality(days) between 1 and 7 and days <@ array[1, 2, 3, 4, 5, 6, 7])
);
create unique index ux_delivery_shift_name on delivery_shift (tenant_id, branch_id, lower(name));

create table delivery_zone (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    branch_id   uuid          not null references branch (id),
    name        varchar(60)   not null,
    charge      numeric(18,4) not null,
    free_from   numeric(18,4),
    is_active   boolean       not null default true,
    created_at  timestamptz   not null,
    created_by  uuid,
    updated_at  timestamptz   not null,
    updated_by  uuid,
    version     bigint        not null default 0,
    constraint uq_delivery_zone_tenant unique (id, tenant_id),
    constraint ck_delivery_zone_name check (length(btrim(name)) > 0),
    constraint ck_delivery_zone_money check (charge >= 0 and (free_from is null or free_from > 0))
);
create unique index ux_delivery_zone_name on delivery_zone (tenant_id, branch_id, lower(name));
-- A PIN code belongs to one area of a branch, so an address has one charge.
create table delivery_zone_pincode (
    tenant_id  uuid        not null references tenant (id),
    branch_id  uuid        not null references branch (id),
    pincode    varchar(6)  not null,
    zone_id    uuid        not null,
    primary key (tenant_id, branch_id, pincode),
    constraint fk_delivery_zone_pincode_zone foreign key (zone_id, tenant_id) references delivery_zone (id, tenant_id) on delete cascade,
    constraint ck_delivery_zone_pincode check (pincode ~ '^[1-9][0-9]{5}$')
);
create index ix_delivery_zone_pincode_zone on delivery_zone_pincode (tenant_id, zone_id);

alter table delivery_rider
    add column vehicle_id     uuid,
    add column shift_id       uuid,
    add column licence_until  date,
    add constraint fk_delivery_rider_vehicle foreign key (vehicle_id, tenant_id) references delivery_vehicle (id, tenant_id),
    add constraint fk_delivery_rider_shift foreign key (shift_id, tenant_id) references delivery_shift (id, tenant_id);

-- delivery_charge: what the area costs, to be put on the bill. It is never added to amount: money collected outside the bill would carry no GST.
alter table delivery_order
    add column pincode          varchar(6),
    add column zone_id          uuid,
    add column delivery_charge  numeric(18,4),
    add constraint fk_delivery_order_zone foreign key (zone_id, tenant_id) references delivery_zone (id, tenant_id),
    add constraint ck_delivery_order_pincode check (pincode ~ '^[1-9][0-9]{5}$'),
    add constraint ck_delivery_order_charge check (delivery_charge >= 0);

create table delivery_order_event (
    id         uuid        primary key,
    tenant_id  uuid        not null references tenant (id),
    order_id   uuid        not null references delivery_order (id),
    status     varchar(10) not null,
    rider_id   uuid,
    at         timestamptz not null,
    by_user    uuid,
    constraint fk_delivery_order_event_rider foreign key (rider_id, tenant_id) references delivery_rider (id, tenant_id),
    constraint ck_delivery_order_event_status check (status in ('NEW', 'ASSIGNED', 'OUT', 'DELIVERED', 'FAILED', 'CANCELLED'))
);
create index ix_delivery_order_event_order on delivery_order_event (tenant_id, order_id, at);
create index ix_delivery_order_event_rider on delivery_order_event (tenant_id, rider_id, at);
-- What is known of older orders: when each was taken and how it stands.
insert into delivery_order_event (id, tenant_id, order_id, status, rider_id, at, by_user)
    select gen_random_uuid(), tenant_id, id, 'NEW', null, created_at, created_by from delivery_order;
insert into delivery_order_event (id, tenant_id, order_id, status, rider_id, at, by_user)
    select gen_random_uuid(), tenant_id, id, status, rider_id, coalesce(delivered_at, updated_at), updated_by from delivery_order where status <> 'NEW';

alter table delivery_vehicle enable row level security;
create policy tenant_isolation on delivery_vehicle using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table delivery_shift enable row level security;
create policy tenant_isolation on delivery_shift using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table delivery_zone enable row level security;
create policy tenant_isolation on delivery_zone using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table delivery_zone_pincode enable row level security;
create policy tenant_isolation on delivery_zone_pincode using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table delivery_order_event enable row level security;
create policy tenant_isolation on delivery_order_event using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('sales.fleet.view', 'See riders, vehicles, shifts, delivery areas and rider performance'),
    ('sales.fleet.manage', 'Change riders, vehicles, shifts and delivery areas');
insert into role_permission (role, permission_code)
    select r.code, p.code from (values ('OWNER'), ('BRANCH_MANAGER')) as r (code) cross join (values ('sales.fleet.view'), ('sales.fleet.manage')) as p (code);
