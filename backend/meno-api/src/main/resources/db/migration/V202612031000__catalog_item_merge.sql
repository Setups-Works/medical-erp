-- catalog: Item merge (/masters/items/merge, CAT-11). A duplicate medicine is merged into another one and kept as
-- history: it is never deleted, only made inactive and pointed at the medicine that survives. Nothing else
-- (stock, batches, purchases, sales) references item yet; those modules must re-point to the survivor when they exist
-- (ItemsMerged event, see modules/catalog/AGENTS.md).

-- Lets an item point at an item of the same tenant with a composite foreign key.
alter table item add constraint uq_item_tenant_id unique (id, tenant_id);

alter table item
    add column merged_into_id uuid,
    add column merged_at      timestamptz,
    add column merged_by      uuid;

-- Same tenant by construction; an item can't be merged into itself.
alter table item add constraint fk_item_merged_into
    foreign key (merged_into_id, tenant_id) references item (id, tenant_id);
alter table item add constraint ck_item_merged_not_self check (merged_into_id is null or merged_into_id <> id);
-- A merged item always says when it was merged and is always inactive (it can't be sold, edited or reactivated).
alter table item add constraint ck_item_merged_state
    check ((merged_into_id is null) = (merged_at is null) and (merged_into_id is null or not is_active));

create index ix_item_tenant_merged_into on item (tenant_id, merged_into_id) where merged_into_id is not null;

-- Permission (ADR-0014). Builder's choice, Prakalya to confirm: merging cannot be undone, so only OWNER and
-- INVENTORY_MANAGER get it; BRANCH_MANAGER can edit a medicine but not merge two.
insert into permission (code, description) values
    ('catalog.item.merge', 'Merge a duplicate medicine into another');

insert into role_permission (role, permission_code) values
    ('OWNER', 'catalog.item.merge'),
    ('INVENTORY_MANAGER', 'catalog.item.merge');
