-- catalog: photos of a medicine (/masters/items/new and edit, CAT-13). The bytes live in the files module
-- (stored_file: JPEG or PNG, checked from the bytes); this table only says which files belong to which medicine and in
-- what order (position 1 is the main photo). A photo is removed from the medicine, never edited. The most photos per
-- medicine and the size limit are configuration (meno.catalog.images); the CHECKs below are only hard ceilings.
create table item_image (
    id            uuid          primary key,
    tenant_id     uuid          not null references tenant (id),
    item_id       uuid          not null,
    file_id       uuid          not null,
    position      integer       not null,
    original_name varchar(255)  not null,
    content_type  varchar(30)   not null,
    size_bytes    bigint        not null,
    created_at    timestamptz   not null,
    created_by    uuid,
    updated_at    timestamptz   not null,
    updated_by    uuid,
    version       bigint        not null default 0,
    constraint fk_item_image_item foreign key (item_id, tenant_id) references item (id, tenant_id),
    constraint fk_item_image_file foreign key (file_id, tenant_id) references stored_file (id, tenant_id),
    constraint uq_item_image_position unique (tenant_id, item_id, position),
    constraint uq_item_image_file unique (tenant_id, file_id),
    constraint ck_item_image_position check (position between 1 and 1000),
    constraint ck_item_image_type check (content_type in ('image/jpeg', 'image/png')),
    constraint ck_item_image_size check (size_bytes between 1 and 5242880),
    constraint ck_item_image_name check (length(original_name) between 1 and 255 and original_name !~ '[[:cntrl:]]')
);
create index ix_item_image_tenant_item on item_image (tenant_id, item_id, position);

alter table item_image enable row level security;
create policy tenant_isolation on item_image using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
