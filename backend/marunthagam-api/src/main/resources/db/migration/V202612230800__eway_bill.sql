-- sales: E-way bill workflow (/gst/eway-bills, WHS-07). MENO prepares and exports the data and records what the person got on
-- the portal; it never generates a bill itself (RESEARCHED_ANSWERS R-69). The threshold is platform reference data, effective-dated.
create table eway_threshold (
    effective_from date          primary key,
    amount         numeric(18,4) not null,
    constraint ck_eway_threshold_amount check (amount > 0)
);
insert into eway_threshold (effective_from, amount) values ('2018-04-01', 50000);

create table eway_bill (
    id                   uuid          primary key,
    tenant_id            uuid          not null references tenant (id),
    branch_id            uuid          not null,
    invoice_id           uuid          not null,
    status               varchar(10)   not null default 'PREPARED',
    doc_no               varchar(40)   not null,
    doc_date             date          not null,
    customer_name        varchar(200),
    consignment_value    numeric(18,4) not null,
    transport_mode       varchar(10)   not null,
    vehicle_type         varchar(10),
    vehicle_no           varchar(15),
    transporter_gstin    varchar(15),
    transporter_name     varchar(200),
    trans_doc_no         varchar(30),
    trans_doc_date       date,
    distance_km          integer       not null,
    ewb_no               varchar(12),
    ewb_generated_on     date,
    valid_until          date,
    cancelled_at         timestamptz,
    cancel_reason        varchar(200),
    created_at           timestamptz   not null,
    created_by           uuid,
    updated_at           timestamptz   not null,
    updated_by           uuid,
    version              bigint        not null default 0,
    constraint fk_eway_bill_invoice foreign key (invoice_id, tenant_id, branch_id) references sales_invoice (id, tenant_id, branch_id),
    constraint ck_eway_bill_status check (status in ('PREPARED', 'GENERATED', 'CANCELLED')),
    constraint ck_eway_bill_mode check (transport_mode in ('ROAD', 'RAIL', 'AIR', 'SHIP')),
    constraint ck_eway_bill_vehicle_type check (vehicle_type is null or vehicle_type in ('REGULAR', 'ODC')),
    constraint ck_eway_bill_vehicle_no check (vehicle_no is null or vehicle_no ~ '^[A-Z0-9][A-Z0-9 -]{3,14}$'),
    constraint ck_eway_bill_transporter_gstin check (transporter_gstin is null or transporter_gstin ~ '^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$'),
    constraint ck_eway_bill_transporter_name check (transporter_name is null or length(btrim(transporter_name)) between 1 and 200),
    constraint ck_eway_bill_trans_doc check ((trans_doc_no is null) = (trans_doc_date is null)
        and (trans_doc_no is null or (trans_doc_no = btrim(trans_doc_no) and length(trans_doc_no) between 1 and 30))),
    constraint ck_eway_bill_distance check (distance_km between 1 and 4000),
    constraint ck_eway_bill_value check (consignment_value > 0),
    -- road needs a vehicle or a transporter; rail, air and ship need the transport document
    constraint ck_eway_bill_part_b check (case when transport_mode = 'ROAD' then vehicle_no is not null or transporter_gstin is not null
        else trans_doc_no is not null end),
    constraint ck_eway_bill_ewb check ((status = 'PREPARED' and ewb_no is null and ewb_generated_on is null and valid_until is null)
        or (status = 'GENERATED' and ewb_no ~ '^[0-9]{12}$' and ewb_generated_on is not null and valid_until is not null and valid_until >= ewb_generated_on)
        or (status = 'CANCELLED')),
    constraint ck_eway_bill_cancel check ((status = 'CANCELLED') = (cancelled_at is not null and cancel_reason is not null)
        and (cancel_reason is null or length(btrim(cancel_reason)) between 1 and 200))
);
-- One live bill per invoice; a cancelled one frees the invoice for a new bill.
create unique index ux_eway_bill_active_invoice on eway_bill (tenant_id, invoice_id) where status <> 'CANCELLED';
create unique index ux_eway_bill_no on eway_bill (tenant_id, ewb_no) where ewb_no is not null and status <> 'CANCELLED';
create index ix_eway_bill_tenant_status on eway_bill (tenant_id, status, doc_date desc);

alter table eway_bill enable row level security;
create policy tenant_isolation on eway_bill using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('sales.eway.view', 'See the invoices that need an e-way bill and the bills prepared for them'),
    ('sales.eway.manage', 'Prepare the data of an e-way bill, export it for the portal and record the number the portal gave');
insert into role_permission (role, permission_code) values
    ('OWNER', 'sales.eway.view'), ('OWNER', 'sales.eway.manage'),
    ('BRANCH_MANAGER', 'sales.eway.view'), ('BRANCH_MANAGER', 'sales.eway.manage'),
    ('ACCOUNTANT', 'sales.eway.view'), ('ACCOUNTANT', 'sales.eway.manage');
