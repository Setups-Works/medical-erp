-- catalog: price defaults and stock defaults of a medicine (/masters/items/new, PRC-12, PRC-13, CAT-27).
-- Stored only: billing and purchase do not apply them yet (the lower of the item's and the role's discount cap wins
-- when they do). ⚠ Ranges are the builder's choice, Prakalya to confirm. Default warehouses (CAT-27) wait for warehouses.
alter table item
    add column purchase_discount_pct numeric(5,2),
    add column sale_discount_pct     numeric(5,2),
    add column max_discount_pct      numeric(5,2),
    add column min_markup_pct        numeric(7,2),
    add column max_markup_pct        numeric(7,2),
    add column commission_pct        numeric(5,2),
    add column lead_time_days        integer,
    add constraint ck_item_purchase_discount check (purchase_discount_pct between 0 and 100),
    add constraint ck_item_sale_discount check (sale_discount_pct between 0 and 100),
    add constraint ck_item_max_discount check (max_discount_pct between 0 and 100),
    add constraint ck_item_discount_order check (sale_discount_pct <= max_discount_pct),
    add constraint ck_item_min_markup check (min_markup_pct between 0 and 1000),
    add constraint ck_item_max_markup check (max_markup_pct between 0 and 1000),
    add constraint ck_item_markup_order check (min_markup_pct <= max_markup_pct),
    add constraint ck_item_commission check (commission_pct between 0 and 100),
    add constraint ck_item_lead_time check (lead_time_days between 0 and 365);

-- Ranked suppliers to buy a medicine from (CAT-27); rank 1 first.
create table item_preferred_supplier (
    tenant_id   uuid         not null references tenant (id),
    item_id     uuid         not null,
    rank        integer      not null,
    party_id    uuid         not null,
    created_at  timestamptz  not null,
    created_by  uuid,
    updated_at  timestamptz  not null,
    updated_by  uuid,
    version     bigint       not null default 0,
    primary key (tenant_id, item_id, rank),
    constraint fk_preferred_item foreign key (item_id, tenant_id) references item (id, tenant_id),
    constraint fk_preferred_party foreign key (party_id, tenant_id) references party (id, tenant_id),
    constraint uq_preferred_supplier unique (tenant_id, item_id, party_id),
    constraint ck_preferred_rank check (rank between 1 and 5)
);
alter table item_preferred_supplier enable row level security;
create policy tenant_isolation on item_preferred_supplier using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
