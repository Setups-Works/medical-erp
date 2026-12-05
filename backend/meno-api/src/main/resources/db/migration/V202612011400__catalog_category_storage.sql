-- catalog: Medicine categories page (/masters/categories, CAT-06). Two tenant masters: item_category (a 2-level tree of
-- either kind CATEGORY or THERAPEUTIC_CLASS, CAT-25 shape) and storage_condition (cold chain, temperature range).
-- Items don't point at them yet (the Add medicine page adds category_id / therapeutic_class_id / storage_condition_id).
-- Access uses the existing catalog.item.manage permission (OW BM IM, the page's roles), so no permission rows here.

create table item_category (
    id          uuid         primary key,
    tenant_id   uuid         not null references tenant (id),
    kind        varchar(20)  not null,
    parent_id   uuid,
    name        varchar(100) not null,
    is_active   boolean      not null default true,
    -- is_top / parent_top let a plain foreign key say "the parent exists, has the same kind and is itself top-level",
    -- which keeps the tree two levels deep without a trigger. parent_top is null (check skipped) for a top-level row.
    is_top      boolean      generated always as (parent_id is null) stored,
    parent_top  boolean      generated always as (case when parent_id is null then null else true end) stored,
    created_at  timestamptz  not null,
    created_by  uuid,
    updated_at  timestamptz  not null,
    updated_by  uuid,
    version     bigint       not null default 0,
    constraint ck_item_category_kind check (kind in ('CATEGORY', 'THERAPEUTIC_CLASS')),
    constraint ck_item_category_name check (length(btrim(name)) between 1 and 100),
    constraint uq_item_category_ref unique (id, tenant_id, kind, is_top),
    constraint fk_item_category_parent foreign key (parent_id, tenant_id, kind, parent_top)
        references item_category (id, tenant_id, kind, is_top)
);
-- One name once under the same parent (and once among the top level), ignoring case.
create unique index ux_item_category_name on item_category
    (tenant_id, kind, coalesce(parent_id, '00000000-0000-0000-0000-000000000000'::uuid), lower(name));
create index ix_item_category_tenant_kind on item_category (tenant_id, kind, parent_id);

alter table item_category enable row level security;
create policy tenant_isolation on item_category using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

create table storage_condition (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    name        varchar(100)  not null,
    min_temp_c  numeric(4, 1),
    max_temp_c  numeric(4, 1),
    cold_chain  boolean       not null default false,
    is_active   boolean       not null default true,
    created_at  timestamptz   not null,
    created_by  uuid,
    updated_at  timestamptz   not null,
    updated_by  uuid,
    version     bigint        not null default 0,
    constraint ck_storage_condition_name check (length(btrim(name)) between 1 and 100),
    -- Sanity bounds for a stored medicine, not a pharmacy rule.
    constraint ck_storage_condition_min check (min_temp_c is null or min_temp_c between -100 and 100),
    constraint ck_storage_condition_max check (max_temp_c is null or max_temp_c between -100 and 100),
    constraint ck_storage_condition_range check (min_temp_c is null or max_temp_c is null or min_temp_c <= max_temp_c)
);
create unique index ux_storage_condition_name on storage_condition (tenant_id, lower(name));

alter table storage_condition enable row level security;
create policy tenant_isolation on storage_condition using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
