-- catalog: Discontinued items (/masters/items/discontinued, CAT-28). A discontinued medicine stays active and visible:
-- it is a flag with a date, a reason and an optional replacement, not a deactivation. Blocking purchase / PO / sale
-- and the returns setting come with those modules (they don't exist yet); catalog.api.CatalogFacade.isDiscontinued is
-- the seam they will call.
--
-- Rules marked "mine" are this task's own choices; Prakalya (BA) to confirm:
--   * the three columns are all set or all clear (the reason is required with the date, the date with the reason);
--   * reason 3 to 200 characters after trimming, no control characters;
--   * a replacement needs the flag, is never the medicine itself and is always the same tenant's medicine;
--   * "not in the future" and "replacement is active and not discontinued" change over time, so a CHECK can't hold
--     them: the service enforces them (CATALOG_ITEM_DISCONTINUE_DATE_FUTURE, CATALOG_ITEM_REPLACEMENT_INVALID).

-- Target of the composite foreign key below, so a replacement can only be a medicine of the same tenant.
alter table item add constraint uq_item_id_tenant unique (id, tenant_id);

alter table item
    add column discontinued_at     date,
    add column discontinued_reason text,
    add column replacement_item_id uuid;

alter table item
    add constraint ck_item_discontinued_state check ((discontinued_at is null) = (discontinued_reason is null)),
    add constraint ck_item_discontinued_reason check (discontinued_reason is null
        or (length(btrim(discontinued_reason)) between 3 and 200 and discontinued_reason !~ '[[:cntrl:]]')),
    add constraint ck_item_replacement_needs_flag check (replacement_item_id is null or discontinued_at is not null),
    add constraint ck_item_replacement_not_self check (replacement_item_id is null or replacement_item_id <> id),
    add constraint fk_item_replacement foreign key (replacement_item_id, tenant_id) references item (id, tenant_id);

-- The page lists only flagged medicines, newest first; the replacement index serves the foreign key's checks.
create index ix_item_tenant_discontinued on item (tenant_id, discontinued_at) where discontinued_at is not null;
create index ix_item_tenant_replacement on item (tenant_id, replacement_item_id) where replacement_item_id is not null;

-- Permission (ADR-0014). PAGES.md: /masters/items/discontinued is for OW IM PH; reading the page's list uses the
-- existing catalog.item.view.
insert into permission (code, description) values
    ('catalog.item.discontinue', 'Mark medicines discontinued or back in use');

insert into role_permission (role, permission_code) values
    ('OWNER', 'catalog.item.discontinue'),
    ('INVENTORY_MANAGER', 'catalog.item.discontinue'),
    ('PHARMACIST', 'catalog.item.discontinue');
