-- Permission for the Medicine export (/masters/items/export, CAT-18). No schema change: the file is built from the
-- existing item and manufacturer tables. PAGES.md: the page is for OW IM (owner, inventory manager); a branch manager
-- or pharmacist can see the list but not take the whole master out as a file.
insert into permission (code, description) values
    ('catalog.item.export', 'Download the medicine list as a file');

insert into role_permission (role, permission_code) values
    ('OWNER', 'catalog.item.export'),
    ('INVENTORY_MANAGER', 'catalog.item.export');
