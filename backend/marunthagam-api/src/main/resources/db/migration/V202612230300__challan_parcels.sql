-- sales: which medicine goes in which parcel (case) of a delivery challan, for the packing slip per case (WHS-20). Set while the challan is PACKED; the
-- challan's own `parcels` count follows the number of cases. A case holds one or more challan lines (a line can be split over several cases); the pieces
-- of a line over all cases may not pass the line's quantity plus free quantity (checked in the service; a case is never over-packed).
create table delivery_challan_parcel (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    challan_id  uuid          not null,
    case_no     integer       not null,
    weight_kg   numeric(9,3),
    note        varchar(200),
    created_at  timestamptz   not null,
    created_by  uuid,
    updated_at  timestamptz   not null,
    updated_by  uuid,
    version     bigint        not null default 0,
    constraint fk_challan_parcel_challan foreign key (challan_id, tenant_id) references delivery_challan (id, tenant_id),
    constraint ck_challan_parcel_case check (case_no between 1 and 999),
    constraint ck_challan_parcel_weight check (weight_kg is null or (weight_kg > 0 and weight_kg < 100000)),
    constraint ck_challan_parcel_note check (note is null or length(btrim(note)) between 1 and 200),
    constraint uq_challan_parcel unique (challan_id, case_no),
    constraint uq_challan_parcel_tenant_id unique (id, tenant_id)
);
create index ix_challan_parcel_challan on delivery_challan_parcel (tenant_id, challan_id);

create table delivery_challan_parcel_line (
    id               uuid          primary key,
    tenant_id        uuid          not null references tenant (id),
    parcel_id        uuid          not null,
    challan_line_no  integer       not null,
    challan_id       uuid          not null,
    qty              numeric(14,3) not null,
    created_at       timestamptz   not null,
    created_by       uuid,
    constraint fk_challan_parcel_line_parcel foreign key (parcel_id, tenant_id) references delivery_challan_parcel (id, tenant_id) on delete cascade,
    constraint fk_challan_parcel_line_line foreign key (challan_id, challan_line_no) references delivery_challan_line (challan_id, line_no),
    constraint ck_challan_parcel_line_qty check (qty > 0 and qty < 100000),
    constraint uq_challan_parcel_line unique (parcel_id, challan_line_no)
);
create index ix_challan_parcel_line_parcel on delivery_challan_parcel_line (tenant_id, parcel_id);

alter table delivery_challan_parcel enable row level security;
create policy tenant_isolation on delivery_challan_parcel using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table delivery_challan_parcel_line enable row level security;
create policy tenant_isolation on delivery_challan_parcel_line using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
