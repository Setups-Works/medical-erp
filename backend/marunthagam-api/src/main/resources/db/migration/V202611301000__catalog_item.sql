-- catalog: the medicine master's core (CAT-01) for the Medicine list (/masters/items). Columns follow the product
-- shape of DrugDB (INT-12): name, composition, manufacturer, dosage form, pack type + quantity, packaging label and
-- Rx flag, so a product picked there (CAT-23 / CAT-24) maps one to one. Only what a pharmacy saves is stored, never
-- a copy of the catalogue (DrugDB terms, R-46). HSN / GST, structured salts, pricing and stock come with the Add
-- medicine page and the taxation module.

-- ---------- search (catalog rule 1) ----------
-- Trigram search needs pg_trgm. On a server where the extension isn't allowed yet (Azure Flexible Server needs it in
-- azure.extensions), the migration still succeeds: search works without the index, only slower.
do $$
begin
    create extension if not exists pg_trgm;
exception when others then
    raise notice 'pg_trgm not available (%); item search runs without the trigram index', sqlerrm;
end
$$;

-- ---------- manufacturer (tenant master) ----------
create table manufacturer (
    id          uuid         primary key,
    tenant_id   uuid         not null references tenant (id),
    name        varchar(200) not null,
    is_active   boolean      not null default true,
    created_at  timestamptz  not null,
    created_by  uuid,
    updated_at  timestamptz  not null,
    updated_by  uuid,
    version     bigint       not null default 0,
    constraint ck_manufacturer_name check (length(btrim(name)) between 1 and 200)
);
create unique index ux_manufacturer_tenant_name on manufacturer (tenant_id, lower(name));

alter table manufacturer enable row level security;
create policy tenant_isolation on manufacturer using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- ---------- item (tenant master) ----------
-- schedule / rx_required stay null until a pharmacist confirms them (neither DrugDB nor any open list carries the
-- schedule, R-46); the Add medicine page requires them before a medicine can be sold (catalog rule 2).
create table item (
    id               uuid          primary key,
    tenant_id        uuid          not null references tenant (id),
    code             varchar(30),
    name             varchar(200)  not null,
    print_name       varchar(200),
    brand            varchar(120),
    generic_name     varchar(300),
    composition      varchar(500),
    manufacturer_id  uuid          references manufacturer (id),
    dosage_form      varchar(60),
    pack_type        varchar(40),
    pack_quantity    numeric(14, 3),
    pack_label       varchar(120),
    schedule         varchar(10),
    rx_required      boolean,
    hsn_code         varchar(8),
    source           varchar(20)   not null default 'MANUAL',
    source_id        varchar(60),
    source_fetched_at timestamptz,
    is_active        boolean       not null default true,
    search_text      text generated always as (lower(
                         name || ' ' || coalesce(brand, '') || ' ' || coalesce(generic_name, '') || ' '
                         || coalesce(composition, '') || ' ' || coalesce(code, ''))) stored,
    created_at       timestamptz   not null,
    created_by       uuid,
    updated_at       timestamptz   not null,
    updated_by       uuid,
    version          bigint        not null default 0,
    constraint ck_item_name check (length(btrim(name)) between 1 and 200),
    constraint ck_item_code check (code is null or code ~ '^[A-Za-z0-9/_-]{1,30}$'),
    constraint ck_item_pack_quantity check (pack_quantity is null or pack_quantity > 0),
    constraint ck_item_hsn check (hsn_code is null or hsn_code ~ '^[0-9]{4}([0-9]{2}){0,2}$'),
    constraint ck_item_source check (source in ('MANUAL', 'DRUGDB', 'PURCHASE_IMPORT')),
    constraint ck_item_source_id check (source = 'MANUAL' or source_id is not null)
);
create unique index ux_item_tenant_code on item (tenant_id, lower(code)) where code is not null;
create index ix_item_tenant_name on item (tenant_id, lower(name), id);
create index ix_item_tenant_manufacturer on item (tenant_id, manufacturer_id);
create index ix_item_tenant_schedule on item (tenant_id, schedule);
create index ix_item_tenant_active on item (tenant_id, is_active);

do $$
begin
    if exists (select 1 from pg_extension where extname = 'pg_trgm') then
        execute 'create index ix_item_search_trgm on item using gin (search_text gin_trgm_ops)';
    end if;
end
$$;

alter table item enable row level security;
create policy tenant_isolation on item using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- ---------- drug schedules (platform list, rule 13) ----------
-- The codes MASTER_FIELDS.md §3.2 lists. Only the list: what each schedule requires (registers, retention) is in
-- COMPLIANCE.md and still ⚠ to verify, so nothing here attaches a rule to a code.
insert into lookup_option (list_code, code, label, sort_order) values
    ('drug_schedule', 'OTC', 'OTC (no prescription)', 1),
    ('drug_schedule', 'G', 'Schedule G', 2),
    ('drug_schedule', 'H', 'Schedule H', 3),
    ('drug_schedule', 'H1', 'Schedule H1', 4),
    ('drug_schedule', 'X', 'Schedule X', 5),
    ('drug_schedule', 'NDPS', 'NDPS', 6);

-- ---------- permission (seed, VALIDATION_AND_BUSINESS_RULES.md §3) ----------
-- PAGES.md: /masters/items is for OW BM PH IM BO.
insert into permission_module (code, label, sort_order) values ('catalog', 'Medicines', 5);

insert into permission (code, description) values
    ('catalog.item.view', 'See the medicine list and medicine details');

insert into role_permission (role, permission_code) values
    ('OWNER', 'catalog.item.view'),
    ('BRANCH_MANAGER', 'catalog.item.view'),
    ('PHARMACIST', 'catalog.item.view'),
    ('INVENTORY_MANAGER', 'catalog.item.view'),
    ('BILLING_OPERATOR', 'catalog.item.view');
