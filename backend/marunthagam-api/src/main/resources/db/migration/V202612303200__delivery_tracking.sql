-- Order tracking for the customer (DLV-02). Only hashes of the links are kept.
-- An order may have several customer links, so sharing it again never breaks one already sent.
create table delivery_tracking_link (
    token_hash varchar(64) primary key,
    tenant_id  uuid        not null references tenant (id),
    order_id   uuid        not null references delivery_order (id),
    created_at timestamptz not null,
    created_by uuid,
    expires_at timestamptz not null,
    constraint ck_delivery_tracking_link_hash check (token_hash ~ '^[0-9a-f]{64}$'),
    constraint ck_delivery_tracking_link_time check (expires_at > created_at)
);
create index ix_delivery_tracking_link_order on delivery_tracking_link (tenant_id, order_id);
-- A rider has one link; making another ends the old one.
create table delivery_rider_link (
    tenant_id  uuid        not null references tenant (id),
    rider_id   uuid        not null,
    token_hash varchar(64) not null,
    created_at timestamptz not null,
    created_by uuid,
    primary key (tenant_id, rider_id),
    constraint uq_delivery_rider_link_hash unique (token_hash),
    constraint fk_delivery_rider_link_rider foreign key (rider_id, tenant_id) references delivery_rider (id, tenant_id),
    constraint ck_delivery_rider_link_hash check (token_hash ~ '^[0-9a-f]{64}$')
);
-- Only the last position, and only while the rider is out: no trail of where a person has been is kept.
create table delivery_rider_location (
    tenant_id uuid         not null references tenant (id),
    rider_id  uuid         not null,
    latitude  numeric(8,5) not null,
    longitude numeric(8,5) not null,
    at        timestamptz  not null,
    primary key (tenant_id, rider_id),
    constraint fk_delivery_rider_location_rider foreign key (rider_id, tenant_id) references delivery_rider (id, tenant_id),
    constraint ck_delivery_rider_location check (latitude between -90 and 90 and longitude between -180 and 180)
);
alter table delivery_tracking_link enable row level security;
create policy tenant_isolation on delivery_tracking_link using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table delivery_rider_link enable row level security;
create policy tenant_isolation on delivery_rider_link using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table delivery_rider_location enable row level security;
create policy tenant_isolation on delivery_rider_location using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());
