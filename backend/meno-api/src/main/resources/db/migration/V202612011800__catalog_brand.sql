-- catalog: Brand master (/masters/brands, CAT-16). A brand is a commercial name (Dolo 650) with the company that makes
-- it (manufacturer) and the company that sells it (marketer); both are rows of the existing manufacturer table, which
-- the Manufacturer master page will extend with contact and GSTIN. Medicines keep their brand as text for now
-- (item.brand); the brand list counts the medicines whose brand text matches a brand's name.
-- Access uses catalog.item.manage (OW BM IM, the page's roles); no permission rows here.

-- Lets a brand point at a manufacturer of the same tenant with a composite foreign key.
alter table manufacturer add constraint uq_manufacturer_tenant_id unique (id, tenant_id);

create table brand (
    id               uuid         primary key,
    tenant_id        uuid         not null references tenant (id),
    name             varchar(120) not null,
    manufacturer_id  uuid,
    marketer_id      uuid,
    is_active        boolean      not null default true,
    created_at       timestamptz  not null,
    created_by       uuid,
    updated_at       timestamptz  not null,
    updated_by       uuid,
    version          bigint       not null default 0,
    constraint ck_brand_name check (length(btrim(name)) between 1 and 120),
    -- MATCH SIMPLE: nothing is checked while the manufacturer / marketer is empty.
    foreign key (manufacturer_id, tenant_id) references manufacturer (id, tenant_id),
    foreign key (marketer_id, tenant_id) references manufacturer (id, tenant_id)
);
-- The same brand once, whatever the case or spacing ("Dolo 650", "dolo  650").
create unique index ux_brand_tenant_name on brand (tenant_id, lower(regexp_replace(btrim(name), '\s+', ' ', 'g')));
create index ix_brand_tenant_manufacturer on brand (tenant_id, manufacturer_id);
create index ix_brand_tenant_marketer on brand (tenant_id, marketer_id);

alter table brand enable row level security;
create policy tenant_isolation on brand using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
