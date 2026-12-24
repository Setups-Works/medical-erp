-- catalog: Generic / salt master (/masters/salts, CAT-15). salt = one active ingredient by name (Paracetamol).
-- composition = a set of salts with a strength and unit each (Paracetamol 650 mg + Caffeine 50 mg). "The same composition
-- is never stored twice" is a unique composition_key per tenant: the sorted salt id : strength : unit of every line, built
-- by the service (a CHECK can't read the lines). Compositions are created and made inactive, not edited: the lines ARE the
-- composition. Medicines don't point at a composition yet (item.composition stays text until the Add medicine page).
-- Access uses catalog.item.view (read) and catalog.item.manage (change); no permission rows here.

-- Units a strength can be given in: platform reference data, codes and labels only (no rule attached).
insert into lookup_option (list_code, code, label, sort_order) values
    ('strength_unit', 'MG', 'mg', 1),
    ('strength_unit', 'MCG', 'mcg', 2),
    ('strength_unit', 'G', 'g', 3),
    ('strength_unit', 'ML', 'ml', 4),
    ('strength_unit', 'IU', 'IU', 5),
    ('strength_unit', 'PCT', '%', 6),
    ('strength_unit', 'MG_ML', 'mg/ml', 7);

create table salt (
    id          uuid         primary key,
    tenant_id   uuid         not null references tenant (id),
    name        varchar(150) not null,
    is_active   boolean      not null default true,
    created_at  timestamptz  not null,
    created_by  uuid,
    updated_at  timestamptz  not null,
    updated_by  uuid,
    version     bigint       not null default 0,
    constraint ck_salt_name check (length(btrim(name)) between 1 and 150),
    constraint uq_salt_tenant unique (id, tenant_id)
);
-- Same salt once, whatever the case or spacing ("Paracetamol", "paracetamol  ").
create unique index ux_salt_tenant_name on salt (tenant_id, lower(regexp_replace(btrim(name), '\s+', ' ', 'g')));

create table composition (
    id               uuid        primary key,
    tenant_id        uuid        not null references tenant (id),
    composition_key  text        not null,
    is_active        boolean     not null default true,
    created_at       timestamptz not null,
    created_by       uuid,
    updated_at       timestamptz not null,
    updated_by       uuid,
    version          bigint      not null default 0,
    constraint ck_composition_key check (length(composition_key) > 0),
    constraint uq_composition_tenant unique (id, tenant_id)
);
create unique index ux_composition_tenant_key on composition (tenant_id, composition_key);

create table composition_line (
    composition_id  uuid          not null,
    salt_id         uuid          not null,
    tenant_id       uuid          not null references tenant (id),
    strength        numeric(12, 3) not null,
    unit_code       varchar(50)   not null,
    unit_list       varchar(50)   not null default 'strength_unit',
    primary key (composition_id, salt_id),
    constraint ck_composition_line_strength check (strength > 0),
    constraint ck_composition_line_unit_list check (unit_list = 'strength_unit'),
    foreign key (composition_id, tenant_id) references composition (id, tenant_id),
    foreign key (salt_id, tenant_id) references salt (id, tenant_id),
    foreign key (unit_list, unit_code) references lookup_option (list_code, code)
);
create index ix_composition_line_salt on composition_line (tenant_id, salt_id);

alter table salt enable row level security;
create policy tenant_isolation on salt using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table composition enable row level security;
create policy tenant_isolation on composition using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table composition_line enable row level security;
create policy tenant_isolation on composition_line using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
