-- catalog: Unit master (/masters/units, CAT-17). The units a pharmacy counts stock and sells in (tablet, strip, box,
-- bottle, ml). allows_decimal says whether a quantity in this unit may have decimals (up to 3, as qty numeric(14,3)):
-- false = whole numbers only. Box -> strip -> tablet conversions are a separate table and page (unit_conversion, P4).
-- No units are seeded: the examples are the pharmacy's to add until the BA confirms a default list (same as categories).
-- Access uses catalog.item.view (read) and catalog.item.manage (change); no permission rows here.

create table unit (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    code            varchar(10)   not null,
    name            varchar(200)  not null,
    allows_decimal  boolean       not null default false,
    is_active       boolean       not null default true,
    created_at      timestamptz   not null,
    created_by      uuid,
    updated_at      timestamptz   not null,
    updated_by      uuid,
    version         bigint        not null default 0,
    -- Stored upper-case by the service, so "TAB" and "tab" can't both exist.
    constraint ck_unit_code check (code ~ '^[A-Z0-9]{1,10}$'),
    constraint ck_unit_name check (length(btrim(name)) between 1 and 200 and name !~ '[[:cntrl:]]'),
    constraint uq_unit_tenant_code unique (tenant_id, code),
    -- Lets unit_conversion (P4) point at a unit of the same tenant with a composite foreign key.
    constraint uq_unit_tenant_id unique (id, tenant_id)
);
-- The same name once, whatever the case or spacing ("Tablet", "tablet  ").
create unique index ux_unit_tenant_name on unit (tenant_id, lower(regexp_replace(btrim(name), '\s+', ' ', 'g')));
create index ix_unit_tenant_active on unit (tenant_id, is_active);

alter table unit enable row level security;
create policy tenant_isolation on unit using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
