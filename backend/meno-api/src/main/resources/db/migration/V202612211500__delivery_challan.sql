-- Delivery challans and dispatch (DOC-01, WHS-05, WHS-20): the goods of a confirmed sales order packed into parcels,
-- handed to a transporter (with the L.R. number) and acknowledged on delivery. A challan is not a tax document and moves
-- no stock: the invoice raised from it does. Quantities are bounded here, so a challan can never carry more than its
-- order line (the service checks the running total, the CHECKs bound each row). Never edited after it ships.

-- The challan line points at the order line it fulfils; a composite foreign key needs this.
alter table sales_order_line
    add constraint uq_sales_order_line_tenant_id unique (id, tenant_id);

create table delivery_challan (
    id               uuid          primary key,
    tenant_id        uuid          not null references tenant (id),
    branch_id        uuid          not null,
    fy_id            uuid          not null,
    doc_no           varchar(40)   not null,
    doc_date         date          not null,
    order_id         uuid          not null,
    party_id         uuid          not null,
    status           varchar(12)   not null default 'PACKED',
    parcels          integer       not null,
    notes            varchar(500),
    transporter_id   uuid,
    vehicle_no       varchar(15),
    lr_no            varchar(30),
    lr_date          date,
    packed_at        timestamptz   not null,
    dispatched_at    timestamptz,
    delivered_at     timestamptz,
    received_by      varchar(100),
    cancelled_at     timestamptz,
    cancel_reason    varchar(200),
    idempotency_key  uuid,
    created_at       timestamptz   not null,
    created_by       uuid,
    updated_at       timestamptz   not null,
    updated_by       uuid,
    version          bigint        not null default 0,
    constraint fk_delivery_challan_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint fk_delivery_challan_fy foreign key (fy_id, tenant_id) references financial_year (id, tenant_id),
    constraint fk_delivery_challan_order foreign key (order_id, tenant_id) references sales_order (id, tenant_id),
    constraint fk_delivery_challan_party foreign key (party_id, tenant_id) references party (id, tenant_id),
    constraint fk_delivery_challan_transporter foreign key (transporter_id, tenant_id) references transporter (id, tenant_id),
    constraint ck_delivery_challan_status check (status in ('PACKED', 'DISPATCHED', 'DELIVERED', 'CANCELLED')),
    constraint ck_delivery_challan_doc_no check (length(btrim(doc_no)) between 1 and 40),
    constraint ck_delivery_challan_parcels check (parcels between 1 and 999),
    constraint ck_delivery_challan_notes check (notes is null or length(btrim(notes)) between 1 and 500),
    constraint ck_delivery_challan_vehicle check (vehicle_no is null or vehicle_no ~ '^[A-Z0-9][A-Z0-9 -]{3,14}$'),
    constraint ck_delivery_challan_lr check (lr_no is null or length(btrim(lr_no)) between 1 and 30),
    constraint ck_delivery_challan_lr_date check (lr_date is null or lr_date >= doc_date),
    constraint ck_delivery_challan_received check (received_by is null or length(btrim(received_by)) between 1 and 100),
    -- The timestamps say where the parcel is: a packed one has neither, a dispatched one has the first, a delivered both.
    constraint ck_delivery_challan_dispatched check (
        (status in ('PACKED') and dispatched_at is null and delivered_at is null)
        or (status = 'DISPATCHED' and dispatched_at is not null and delivered_at is null)
        or (status = 'DELIVERED' and dispatched_at is not null and delivered_at is not null)
        or status = 'CANCELLED'),
    constraint ck_delivery_challan_delivered check ((status = 'DELIVERED') = (received_by is not null)),
    constraint ck_delivery_challan_cancelled check ((status = 'CANCELLED') = (cancelled_at is not null)),
    constraint ck_delivery_challan_reason check ((status = 'CANCELLED') = (cancel_reason is not null)
        and (cancel_reason is null or length(btrim(cancel_reason)) between 1 and 200)),
    constraint uq_delivery_challan_tenant_id unique (id, tenant_id),
    constraint uq_delivery_challan_doc_no unique (tenant_id, branch_id, fy_id, doc_no)
);
create unique index ux_delivery_challan_idempotency on delivery_challan (tenant_id, idempotency_key)
    where idempotency_key is not null;
create index ix_delivery_challan_list on delivery_challan (tenant_id, doc_date desc, id desc);
create index ix_delivery_challan_order on delivery_challan (tenant_id, order_id, status);
create index ix_delivery_challan_party on delivery_challan (tenant_id, party_id);
create index ix_delivery_challan_status on delivery_challan (tenant_id, status);

create table delivery_challan_line (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    challan_id      uuid          not null,
    line_no         integer       not null,
    order_line_id   uuid          not null,
    item_id         uuid          not null references item (id),
    qty             numeric(14,3) not null,
    free_qty        numeric(14,3) not null default 0,
    created_at      timestamptz   not null,
    created_by      uuid,
    updated_at      timestamptz   not null,
    updated_by      uuid,
    version         bigint        not null default 0,
    constraint fk_delivery_challan_line_challan foreign key (challan_id, tenant_id) references delivery_challan (id, tenant_id),
    constraint fk_delivery_challan_line_order_line foreign key (order_line_id, tenant_id) references sales_order_line (id, tenant_id),
    constraint ck_delivery_challan_line_no check (line_no >= 1),
    constraint ck_delivery_challan_line_qty check (qty > 0 and qty < 100000),
    constraint ck_delivery_challan_line_free check (free_qty >= 0 and free_qty < 100000),
    constraint uq_delivery_challan_line_no unique (challan_id, line_no),
    constraint uq_delivery_challan_line_order_line unique (challan_id, order_line_id)
);
create index ix_delivery_challan_line_order_line on delivery_challan_line (tenant_id, order_line_id);
create index ix_delivery_challan_line_challan on delivery_challan_line (tenant_id, challan_id);

alter table delivery_challan enable row level security;
create policy tenant_isolation on delivery_challan using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table delivery_challan_line enable row level security;
create policy tenant_isolation on delivery_challan_line using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- Number series document type (PLT-05); the number comes from /admin/number-series.
insert into lookup_option (list_code, code, label, sort_order) values ('document_type', 'DC', 'Delivery challan', 17);

insert into permission (code, description) values
    ('sales.challan.view', 'See delivery challans and the dispatch register'),
    ('sales.challan.manage', 'Pack, dispatch, deliver and cancel delivery challans');
insert into role_permission (role, permission_code) values
    ('OWNER', 'sales.challan.view'),
    ('OWNER', 'sales.challan.manage'),
    ('BRANCH_MANAGER', 'sales.challan.view'),
    ('BRANCH_MANAGER', 'sales.challan.manage');
