-- catalog: Add medicine (/masters/items/new, CAT-01, CAT-02, CAT-14, CAT-25). A medicine now carries the product identity
-- and control fields (department, nature, category, therapeutic class, storage condition, pack / loose unit, shelf life,
-- warranty, barcode / batch flags, remarks) and its own GST (tax_rate_id + tax_inclusive).
--
-- GST of a medicine is never typed: when its HSN has a mapping on the day (hsn_tax) that rate applies; only when it has
-- none does the medicine's own rate (tax_rate_id, "non-pharma items keep their own GST", CAT-14) apply. Nothing is
-- stored twice, so a rate change on the tax master reaches every medicine at once.
--
-- Builder's rules, Prakalya to confirm: the department and nature lists are the ones in MASTER_FIELDS.md (codes and
-- labels only, no rule attached); only the PHARMA department is "pharma" for the always-batch-enabled rule; a medicine
-- with a loose unit also has a pack unit and they differ; shelf life 1-600 months and warranty 1-600 months are sanity
-- bounds, not business limits. Existing medicines keep nulls (department) or the defaults (GOODS, flags on).
-- Access uses catalog.item.manage; no permission rows here.

insert into lookup_option (list_code, code, label, sort_order) values
    ('item_department', 'PHARMA', 'Pharma', 1),
    ('item_department', 'OTC', 'OTC', 2),
    ('item_department', 'SURGICAL', 'Surgical', 3),
    ('item_department', 'FMCG', 'FMCG', 4),
    ('item_department', 'COSMETICS', 'Cosmetics', 5),
    ('item_department', 'AYURVEDA', 'Ayurveda', 6),
    ('item_department', 'VETERINARY', 'Veterinary', 7),
    ('item_nature', 'GOODS', 'Finished goods', 1),
    ('item_nature', 'CONSUMABLE', 'Consumable', 2),
    ('item_nature', 'SERVICE', 'Service', 3),
    ('item_nature', 'ASSET', 'Asset', 4);

alter table storage_condition add constraint uq_storage_condition_tenant_id unique (id, tenant_id);

alter table item
    add column department          varchar(50),
    add column department_list     varchar(50) not null default 'item_department',
    add column nature              varchar(50) not null default 'GOODS',
    add column nature_list         varchar(50) not null default 'item_nature',
    add column category_id         uuid,
    add column therapeutic_class_id uuid,
    add column storage_condition_id uuid,
    add column pack_unit_id        uuid,
    add column loose_unit_id       uuid,
    add column tax_rate_id         uuid,
    add column tax_inclusive       boolean not null default false,
    add column shelf_life_months   integer,
    add column warranty_months     integer,
    add column barcode_enabled     boolean not null default true,
    add column batch_enabled       boolean not null default true,
    add column remarks             varchar(500);

alter table item
    add constraint ck_item_department_list check (department_list = 'item_department'),
    add constraint ck_item_nature_list check (nature_list = 'item_nature'),
    add constraint fk_item_department foreign key (department_list, department) references lookup_option (list_code, code),
    add constraint fk_item_nature foreign key (nature_list, nature) references lookup_option (list_code, code),
    -- Composite keys keep every link inside the medicine's own tenant (and the right kind of category, top or sub).
    add constraint fk_item_pack_unit foreign key (pack_unit_id, tenant_id) references unit (id, tenant_id),
    add constraint fk_item_loose_unit foreign key (loose_unit_id, tenant_id) references unit (id, tenant_id),
    add constraint fk_item_tax_rate foreign key (tax_rate_id, tenant_id) references tax_rate (id, tenant_id),
    add constraint fk_item_storage_condition foreign key (storage_condition_id, tenant_id) references storage_condition (id, tenant_id),
    add constraint ck_item_units check (loose_unit_id is null or (pack_unit_id is not null and pack_unit_id <> loose_unit_id)),
    add constraint ck_item_shelf_life check (shelf_life_months is null or shelf_life_months between 1 and 600),
    add constraint ck_item_warranty check (warranty_months is null or warranty_months between 1 and 600),
    add constraint ck_item_remarks check (remarks is null or (length(btrim(remarks)) between 1 and 500 and remarks !~ '[[:cntrl:]]')),
    -- Pharma items are always batch-enabled (MASTER_FIELDS.md 3.1).
    add constraint ck_item_pharma_batch check (department is distinct from 'PHARMA' or batch_enabled);

-- The category and the therapeutic class point at item_category rows of the matching kind (any level).
alter table item_category add constraint uq_item_category_kind unique (id, tenant_id, kind);
alter table item
    add column category_kind varchar(20) not null default 'CATEGORY',
    add column class_kind    varchar(20) not null default 'THERAPEUTIC_CLASS',
    add constraint ck_item_category_kind check (category_kind = 'CATEGORY' and class_kind = 'THERAPEUTIC_CLASS'),
    add constraint fk_item_category foreign key (category_id, tenant_id, category_kind) references item_category (id, tenant_id, kind),
    add constraint fk_item_therapeutic_class foreign key (therapeutic_class_id, tenant_id, class_kind) references item_category (id, tenant_id, kind);


create index ix_item_tenant_category on item (tenant_id, category_id);
create index ix_item_tenant_department on item (tenant_id, department);
create index ix_item_tenant_tax_rate on item (tenant_id, tax_rate_id) where tax_rate_id is not null;
