-- trade: a retailer on MENO orders from a distributor on MENO (MKT-03, /wholesale/distributor-orders).
-- These are the only rows two businesses share. tenant_id is the owner (the distributor for a connection, the retailer
-- for an order); the other business is named on the row and the policy lets exactly those two see it. Everything else
-- (items, rates, stock, orders) stays in its own business: each side is read and written as itself.
create table trade_connection (
    id                 uuid         primary key,
    tenant_id          uuid         not null references tenant (id),
    branch_id          uuid         not null,
    customer_id        uuid         not null,
    distributor_name   varchar(200) not null,
    show_stock_qty     boolean      not null default true,
    status             varchar(10)  not null default 'INVITED',
    code_hash          varchar(64),
    code_expires_at    timestamptz,
    retailer_tenant_id uuid         references tenant (id),
    retailer_name      varchar(200),
    supplier_id        uuid,
    joined_at          timestamptz,
    ended_at           timestamptz,
    ended_by_side      varchar(12),
    created_at         timestamptz  not null,
    created_by         uuid,
    updated_at         timestamptz  not null,
    updated_by         uuid,
    version            bigint       not null default 0,
    constraint fk_trade_connection_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint fk_trade_connection_customer foreign key (customer_id, tenant_id) references party (id, tenant_id),
    constraint fk_trade_connection_supplier foreign key (supplier_id, retailer_tenant_id) references party (id, tenant_id),
    constraint ck_trade_connection_status check (status in ('INVITED', 'ACTIVE', 'ENDED')),
    constraint ck_trade_connection_not_self check (retailer_tenant_id is null or retailer_tenant_id <> tenant_id),
    constraint ck_trade_connection_code check ((status = 'INVITED') = (code_hash is not null)
        and (code_hash is null) = (code_expires_at is null)),
    constraint ck_trade_connection_joined check ((retailer_tenant_id is null) = (joined_at is null)
        and (retailer_tenant_id is null) = (supplier_id is null) and (retailer_tenant_id is null) = (retailer_name is null)
        and (status <> 'ACTIVE' or retailer_tenant_id is not null) and (status <> 'INVITED' or retailer_tenant_id is null)),
    constraint ck_trade_connection_ended check ((status = 'ENDED') = (ended_at is not null)
        and (ended_at is null) = (ended_by_side is null)
        and (ended_by_side is null or ended_by_side in ('DISTRIBUTOR', 'RETAILER')))
);
create unique index ux_trade_connection_code on trade_connection (code_hash) where code_hash is not null;
-- One live link between the same two businesses.
create unique index ux_trade_connection_pair on trade_connection (tenant_id, retailer_tenant_id) where status = 'ACTIVE';
create index ix_trade_connection_tenant on trade_connection (tenant_id, status, created_at desc);
create index ix_trade_connection_retailer on trade_connection (retailer_tenant_id, status) where retailer_tenant_id is not null;
create index ix_trade_connection_customer on trade_connection (tenant_id, customer_id);

-- Which of the retailer's medicines a distributor's medicine is. Belongs to the retailer only.
create table trade_item_map (
    id                  uuid        primary key,
    tenant_id           uuid        not null references tenant (id),
    connection_id       uuid        not null references trade_connection (id),
    distributor_item_id uuid        not null references item (id),
    item_id             uuid        not null,
    matched_by          varchar(10) not null,
    created_at          timestamptz not null,
    created_by          uuid,
    updated_at          timestamptz not null,
    updated_by          uuid,
    version             bigint      not null default 0,
    constraint fk_trade_item_map_item foreign key (item_id, tenant_id) references item (id, tenant_id),
    constraint ck_trade_item_map_by check (matched_by in ('BARCODE', 'NAME', 'PERSON', 'ADDED')),
    constraint uq_trade_item_map unique (tenant_id, connection_id, distributor_item_id)
);
create index ix_trade_item_map_item on trade_item_map (tenant_id, item_id);

create table trade_order (
    id                    uuid          primary key,
    tenant_id             uuid          not null references tenant (id),
    distributor_tenant_id uuid          not null references tenant (id),
    connection_id         uuid          not null references trade_connection (id),
    purchase_order_id     uuid          not null,
    purchase_order_no     varchar(40)   not null,
    sales_order_id        uuid,
    sales_order_no        varchar(40),
    status                varchar(10)   not null default 'WAITING',
    waiting_for           varchar(12),
    reason                varchar(200),
    notes                 varchar(500),
    expected_date         date,
    total                 numeric(18,4) not null,
    sent_at               timestamptz,
    answered_at           timestamptz,
    idempotency_key       uuid          not null,
    created_at            timestamptz   not null,
    created_by            uuid,
    updated_at            timestamptz   not null,
    updated_by            uuid,
    version               bigint        not null default 0,
    constraint fk_trade_order_po foreign key (purchase_order_id, tenant_id) references purchase_order (id, tenant_id),
    constraint fk_trade_order_so foreign key (sales_order_id, distributor_tenant_id) references sales_order (id, tenant_id),
    constraint ck_trade_order_status check (status in ('WAITING', 'SENT', 'ACCEPTED', 'REFUSED', 'WITHDRAWN')),
    constraint ck_trade_order_waiting check (waiting_for is null
        or (status = 'WAITING' and waiting_for in ('APPROVAL', 'DISTRIBUTOR'))),
    constraint ck_trade_order_sent check ((sales_order_id is null) = (sent_at is null)
        and (sales_order_id is null) = (sales_order_no is null)
        and (status not in ('SENT', 'ACCEPTED', 'REFUSED') or sales_order_id is not null)
        and (status <> 'WAITING' or sales_order_id is null)),
    constraint ck_trade_order_not_self check (tenant_id <> distributor_tenant_id),
    constraint ck_trade_order_total check (total >= 0),
    constraint uq_trade_order_key unique (tenant_id, idempotency_key),
    constraint uq_trade_order_po unique (purchase_order_id),
    constraint uq_trade_order_so unique (sales_order_id)
);
create index ix_trade_order_tenant on trade_order (tenant_id, created_at desc, id desc);
create index ix_trade_order_distributor on trade_order (distributor_tenant_id, sales_order_id);
create index ix_trade_order_connection on trade_order (connection_id);

-- What was agreed when the order was placed (a snapshot: later price changes don't touch it).
create table trade_order_line (
    id                  uuid          primary key,
    tenant_id           uuid          not null references tenant (id),
    order_id            uuid          not null references trade_order (id),
    line_no             integer       not null,
    item_id             uuid          not null,
    item_name           varchar(250)  not null,
    distributor_item_id uuid          not null references item (id),
    distributor_code    varchar(40),
    distributor_name    varchar(250)  not null,
    hsn_code            varchar(8),
    gst_rate            numeric(7,4),
    qty                 numeric(14,3) not null,
    free_qty            numeric(14,3) not null default 0,
    rate                numeric(18,4) not null,
    discount_pct        numeric(5,2)  not null default 0,
    net_rate            numeric(18,4) not null,
    amount              numeric(18,4) not null,
    created_at          timestamptz   not null,
    created_by          uuid,
    constraint fk_trade_order_line_item foreign key (item_id, tenant_id) references item (id, tenant_id),
    constraint ck_trade_order_line_qty check (qty > 0 and qty < 100000 and free_qty >= 0 and free_qty < 100000),
    constraint ck_trade_order_line_rate check (rate > 0 and rate < 1000000 and discount_pct between 0 and 100),
    constraint ck_trade_order_line_net check (net_rate = round(rate * (100 - discount_pct) / 100, 4)),
    constraint ck_trade_order_line_amount check (amount = round(qty * rate * (100 - discount_pct) / 100, 4)),
    constraint uq_trade_order_line_no unique (order_id, line_no),
    constraint uq_trade_order_line_item unique (order_id, distributor_item_id)
);
create index ix_trade_order_line_tenant on trade_order_line (tenant_id, order_id);

-- The two businesses of a shared row never change once set, whoever writes it.
create function trade_parties_fixed() returns trigger language plpgsql as $$
begin
    if new.tenant_id <> old.tenant_id then
        raise exception 'the owner of a % row is fixed', tg_table_name using errcode = 'check_violation';
    end if;
    if tg_table_name = 'trade_connection' then
        if old.retailer_tenant_id is not null and new.retailer_tenant_id is distinct from old.retailer_tenant_id then
            raise exception 'the retailer of a connection is fixed' using errcode = 'check_violation';
        end if;
        if old.status = 'ENDED' and new.status <> 'ENDED' then
            raise exception 'an ended connection stays ended' using errcode = 'check_violation';
        end if;
    elsif new.distributor_tenant_id <> old.distributor_tenant_id or new.purchase_order_id <> old.purchase_order_id
            or new.connection_id <> old.connection_id or new.total <> old.total then
        raise exception 'a placed order is fixed' using errcode = 'check_violation';
    end if;
    return new;
end $$;
create trigger trg_trade_connection_fixed before update on trade_connection for each row execute function trade_parties_fixed();
create trigger trg_trade_order_fixed before update on trade_order for each row execute function trade_parties_fixed();

alter table trade_connection enable row level security;
create policy tenant_isolation on trade_connection
    using (tenant_id = app_current_tenant() or retailer_tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or retailer_tenant_id = app_current_tenant() or app_rls_bypass());
alter table trade_item_map enable row level security;
create policy tenant_isolation on trade_item_map using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table trade_order enable row level security;
create policy tenant_isolation on trade_order
    using (tenant_id = app_current_tenant() or distributor_tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or distributor_tenant_id = app_current_tenant() or app_rls_bypass());
alter table trade_order_line enable row level security;
create policy tenant_isolation on trade_order_line using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into lookup_option (list_code, code, label, sort_order) values ('order_source', 'MENO', 'Sent from MENO', 5);

insert into permission_module (code, label, sort_order) values ('trade', 'Online ordering', 9);
insert into permission (code, description) values
    ('trade.connection.manage', 'Invite retailers, join distributors and end online ordering links');
insert into role_permission (role, permission_code) values
    ('OWNER', 'trade.connection.manage'), ('BRANCH_MANAGER', 'trade.connection.manage');
