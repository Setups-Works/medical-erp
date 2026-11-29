-- catalog: Edit medicine (/masters/items/[id]/edit, CAT-01). No table changes: item already carries version and the
-- audit columns. Only the permission to change a medicine (VALIDATION_AND_BUSINESS_RULES.md §3); PAGES.md gives the
-- page to OW BM IM.
insert into permission (code, description) values
    ('catalog.item.manage', 'Change medicine details');

insert into role_permission (role, permission_code) values
    ('OWNER', 'catalog.item.manage'),
    ('BRANCH_MANAGER', 'catalog.item.manage'),
    ('INVENTORY_MANAGER', 'catalog.item.manage');
