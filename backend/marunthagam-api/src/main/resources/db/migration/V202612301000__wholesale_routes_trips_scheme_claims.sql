-- WHS-11 route visit days, WHS-12 delivery trips, WHS-14 scheme claims on manufacturers.
create table route_visit_day (
    tenant_id  uuid        not null references tenant (id),
    route_id   uuid        not null references sales_route (id),
    weekday    integer     not null check (weekday between 1 and 7),
    created_at timestamptz not null default now(),
    created_by uuid,
    updated_at timestamptz not null default now(),
    updated_by uuid,
    version    bigint      not null default 0,
    primary key (tenant_id, route_id, weekday)
);
create index ix_route_visit_day_tenant on route_visit_day (tenant_id);
alter table route_visit_day enable row level security;
create policy tenant_isolation on route_visit_day using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

create table delivery_trip (
    id         uuid        primary key,
    tenant_id  uuid        not null references tenant (id),
    trip_date  date        not null,
    route_id   uuid        not null references sales_route (id),
    vehicle_no varchar(20) not null check (btrim(vehicle_no) <> ''),
    driver     varchar(100) not null check (btrim(driver) <> ''),
    status     varchar(10) not null default 'PLANNED' check (status in ('PLANNED', 'CANCELLED')),
    created_at timestamptz not null default now(),
    created_by uuid,
    updated_at timestamptz not null default now(),
    updated_by uuid,
    version    bigint      not null default 0,
    unique (id, tenant_id)
);
create index ix_delivery_trip_tenant on delivery_trip (tenant_id);
alter table delivery_trip enable row level security;
create policy tenant_isolation on delivery_trip using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

create table delivery_trip_challan (
    tenant_id  uuid        not null references tenant (id),
    trip_id    uuid        not null,
    challan_id uuid        not null references delivery_challan (id),
    created_at timestamptz not null default now(),
    created_by uuid,
    updated_at timestamptz not null default now(),
    updated_by uuid,
    version    bigint      not null default 0,
    primary key (tenant_id, challan_id),
    foreign key (trip_id, tenant_id) references delivery_trip (id, tenant_id)
);
create index ix_delivery_trip_challan_tenant on delivery_trip_challan (tenant_id);
alter table delivery_trip_challan enable row level security;
create policy tenant_isolation on delivery_trip_challan using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

create table scheme_claim (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    manufacturer_id uuid          not null references manufacturer (id),
    from_date       date          not null,
    to_date         date          not null,
    claimed         numeric(18,4) not null check (claimed > 0),
    received        numeric(18,4) check (received >= 0),
    reference       varchar(60),
    status          varchar(10)   not null default 'SUBMITTED' check (status in ('SUBMITTED', 'SETTLED')),
    check (from_date <= to_date),
    created_at timestamptz not null default now(),
    created_by uuid,
    updated_at timestamptz not null default now(),
    updated_by uuid,
    version    bigint      not null default 0,
    unique (id, tenant_id)
);
create index ix_scheme_claim_tenant on scheme_claim (tenant_id);
alter table scheme_claim enable row level security;
create policy tenant_isolation on scheme_claim using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

