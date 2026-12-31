-- catalog: Bundles / kits (/masters/items/bundles, CAT-26). A bundle is ONE sellable line made of component medicines
-- (a dressing kit = bandage + gauze + tape). It is its own pair of tables, not a flagged `item` row: an item carries
-- schedule, HSN, pack, barcodes and shows up in the Medicine list and search, none of which fits a kit, and it keeps a
-- component from ever being a bundle (no nesting) by construction. The planned `item_bundle(bundle_item_id, ...)` shape in
-- DATA_MODEL.md is replaced by a header and a line table.
-- No price is stored: pricing is not built, and a kit's price is not the sum of its parts by rule. Stock is taken from the
-- components when a bundle is SOLD; billing does not read bundles yet, so nothing here moves stock.
-- Access: new permissions catalog.bundle.view / catalog.bundle.manage for OWNER and INVENTORY_MANAGER (PAGES.md: OW IM).
-- The builder's choices (Prakalya to confirm) are listed in modules/catalog/AGENTS.md.

create table item_bundle (
    id               uuid          primary key,
    tenant_id        uuid          not null references tenant (id),
    code             varchar(30),
    name             varchar(200)  not null,
    barcode          varchar(48),
    is_active        boolean       not null default true,
    idempotency_key  uuid,
    created_at       timestamptz   not null,
    created_by       uuid,
    updated_at       timestamptz   not null,
    updated_by       uuid,
    version          bigint        not null default 0,
    constraint ck_item_bundle_name check (length(btrim(name)) between 1 and 200 and name !~ '[[:cntrl:]]'),
    constraint ck_item_bundle_code check (code is null or code ~ '^[A-Za-z0-9._/-]{1,30}$'),
    constraint ck_item_bundle_barcode check (barcode is null or barcode ~ '^[A-Za-z0-9._/-]{3,48}$'),
    constraint uq_item_bundle_id_tenant unique (id, tenant_id)
);
-- Name, code and barcode are each unique per business whatever the case or spacing (only the name has spaces to fold).
create unique index ux_item_bundle_name on item_bundle (tenant_id, lower(regexp_replace(btrim(name), '\s+', ' ', 'g')));
create unique index ux_item_bundle_code on item_bundle (tenant_id, lower(code)) where code is not null;
create unique index ux_item_bundle_barcode on item_bundle (tenant_id, lower(barcode)) where barcode is not null;
create unique index ux_item_bundle_idempotency on item_bundle (tenant_id, idempotency_key) where idempotency_key is not null;
create index ix_item_bundle_tenant_active on item_bundle (tenant_id, is_active);

-- One row per component. A medicine appears once in a bundle (primary key). "At least 2 components" and "at most N" are
-- the service's checks (N is configuration, meno.catalog.bundle.max-components): a CHECK cannot count rows.
create table item_bundle_line (
    bundle_id   uuid           not null,
    item_id     uuid           not null,
    tenant_id   uuid           not null references tenant (id),
    line_no    integer        not null,
    qty         numeric(14,4)  not null,
    created_at  timestamptz    not null,
    created_by  uuid,
    updated_at  timestamptz    not null,
    updated_by  uuid,
    version     bigint         not null default 0,
    constraint pk_item_bundle_line primary key (bundle_id, item_id),
    constraint fk_item_bundle_line_bundle foreign key (bundle_id, tenant_id) references item_bundle (id, tenant_id),
    constraint fk_item_bundle_line_item foreign key (item_id, tenant_id) references item (id, tenant_id),
    constraint ck_item_bundle_line_qty check (qty > 0 and qty < 100000),
    constraint ck_item_bundle_line_no check (line_no >= 1)
);
create index ix_item_bundle_line_item on item_bundle_line (tenant_id, item_id);
create unique index ux_item_bundle_line_no on item_bundle_line (bundle_id, line_no);

alter table item_bundle enable row level security;
create policy tenant_isolation on item_bundle using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table item_bundle_line enable row level security;
create policy tenant_isolation on item_bundle_line using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
