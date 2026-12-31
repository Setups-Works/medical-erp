-- purchase: what the import mapping wizard remembers per supplier (/purchase/import, PUR-04, Hub #512): which file
-- column is which field, and which of the supplier's item codes is which of our medicines.
-- ⚠ Who may use it (owner and inventory manager, as PAGES.md says OW IM) is from the page list.
create table supplier_import_mapping (
    tenant_id   uuid         not null references tenant (id),
    party_id    uuid         not null,
    columns     jsonb        not null,
    created_at  timestamptz  not null,
    created_by  uuid,
    updated_at  timestamptz  not null,
    updated_by  uuid,
    version     bigint       not null default 0,
    primary key (tenant_id, party_id),
    constraint fk_import_mapping_party foreign key (party_id, tenant_id) references party (id, tenant_id),
    constraint ck_import_mapping_columns check (jsonb_typeof(columns) = 'object')
);
create table supplier_item_map (
    tenant_id      uuid         not null references tenant (id),
    party_id       uuid         not null,
    supplier_code  varchar(60)  not null,
    item_id        uuid         not null,
    created_at     timestamptz  not null,
    created_by     uuid,
    updated_at     timestamptz  not null,
    updated_by     uuid,
    version        bigint       not null default 0,
    primary key (tenant_id, party_id, supplier_code),
    constraint fk_supplier_item_party foreign key (party_id, tenant_id) references party (id, tenant_id),
    constraint fk_supplier_item_item foreign key (item_id, tenant_id) references item (id, tenant_id),
    constraint ck_supplier_item_code check (supplier_code = lower(btrim(supplier_code))
        and char_length(supplier_code) between 1 and 60)
);
create index ix_supplier_item_map_item on supplier_item_map (tenant_id, item_id);

alter table supplier_import_mapping enable row level security;
create policy tenant_isolation on supplier_import_mapping using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table supplier_item_map enable row level security;
create policy tenant_isolation on supplier_item_map using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('purchase.import.manage', 'Map a supplier''s bill file to our fields and medicines');
insert into role_permission (role, permission_code) values
    ('OWNER', 'purchase.import.manage'),
    ('INVENTORY_MANAGER', 'purchase.import.manage');
