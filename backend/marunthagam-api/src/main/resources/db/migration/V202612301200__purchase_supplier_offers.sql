-- purchase: the current rate, scheme and stock list of a distributor who is not on MENO (PUR-18, /purchase/marketplace).
-- One list per supplier: loading a new one replaces it. A distributor on MENO is never stored here; it is read live.
create table supplier_offer_list (
    id          uuid         primary key,
    tenant_id   uuid         not null references tenant (id),
    party_id    uuid         not null,
    as_of       date         not null,
    valid_to    date         not null,
    file_name   varchar(200),
    columns     jsonb        not null default '{}',
    created_at  timestamptz  not null,
    created_by  uuid,
    updated_at  timestamptz  not null,
    updated_by  uuid,
    version     bigint       not null default 0,
    constraint fk_supplier_offer_list_party foreign key (party_id, tenant_id) references party (id, tenant_id),
    constraint ck_supplier_offer_list_dates check (valid_to >= as_of),
    constraint ck_supplier_offer_list_columns check (jsonb_typeof(columns) = 'object'),
    constraint uq_supplier_offer_list_party unique (tenant_id, party_id),
    constraint uq_supplier_offer_list_tenant unique (id, tenant_id)
);

-- item_id null: nobody has said yet which of our medicines it is. stock_qty null: the list doesn't say.
create table supplier_offer (
    id             uuid          primary key,
    tenant_id      uuid          not null references tenant (id),
    list_id        uuid          not null,
    line_no        integer       not null,
    supplier_code  varchar(60),
    name           varchar(250)  not null,
    pack_label     varchar(60),
    manufacturer   varchar(200),
    item_id        uuid,
    matched_by     varchar(10),
    rate           numeric(18,4) not null,
    discount_pct   numeric(5,2)  not null default 0,
    scheme_buy     numeric(14,3),
    scheme_free    numeric(14,3),
    stock_qty      numeric(14,3),
    created_at     timestamptz   not null,
    created_by     uuid,
    updated_at     timestamptz   not null,
    updated_by     uuid,
    version        bigint        not null default 0,
    constraint fk_supplier_offer_list foreign key (list_id, tenant_id) references supplier_offer_list (id, tenant_id) on delete cascade,
    constraint fk_supplier_offer_item foreign key (item_id, tenant_id) references item (id, tenant_id),
    constraint ck_supplier_offer_name check (length(btrim(name)) between 1 and 250),
    constraint ck_supplier_offer_match check ((item_id is null) = (matched_by is null)
        and (matched_by is null or matched_by in ('CODE', 'NAME', 'PERSON'))),
    constraint ck_supplier_offer_rate check (rate > 0 and rate < 1000000),
    constraint ck_supplier_offer_discount check (discount_pct between 0 and 100),
    constraint ck_supplier_offer_scheme check ((scheme_buy is null and scheme_free is null)
        or (scheme_buy > 0 and scheme_buy < 100000 and scheme_free > 0 and scheme_free < 100000)),
    constraint ck_supplier_offer_stock check (stock_qty is null or (stock_qty >= 0 and stock_qty < 1000000000)),
    constraint uq_supplier_offer_line unique (list_id, line_no)
);
create index ix_supplier_offer_item on supplier_offer (tenant_id, item_id) where item_id is not null;
create index ix_supplier_offer_unmatched on supplier_offer (tenant_id, list_id) where item_id is null;

alter table supplier_offer_list enable row level security;
create policy tenant_isolation on supplier_offer_list using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table supplier_offer enable row level security;
create policy tenant_isolation on supplier_offer using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('purchase.offer.manage', 'Load and match the price lists of distributors who are not on MENO');
insert into role_permission (role, permission_code) values
    ('OWNER', 'purchase.offer.manage'), ('INVENTORY_MANAGER', 'purchase.offer.manage');
