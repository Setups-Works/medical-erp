-- permissions of the Rack management (CAT-07), Expiry dashboard (INV-05) and Stock adjustment (INV-07) pages (ADR-0014).
-- All role grants are the builder's choice, Prakalya to confirm (PAGES.md: racks and adjustments are for OW BM IM):
--   catalog.rack.view          see rack locations                          OWNER, BRANCH_MANAGER, INVENTORY_MANAGER, PHARMACIST
--   catalog.rack.manage        add, change and deactivate racks            OWNER, INVENTORY_MANAGER
--   inventory.adjustment.view  see stock adjustments and their reasons     OWNER, BRANCH_MANAGER, INVENTORY_MANAGER, PHARMACIST
--   inventory.adjustment.create  record an adjustment, cancel your own     OWNER, BRANCH_MANAGER, INVENTORY_MANAGER, PHARMACIST
--   inventory.adjustment.approve approve or reject someone else's          OWNER, BRANCH_MANAGER
-- The Expiry dashboard reads stock, so it uses the existing inventory.stock.view.
insert into permission (code, description) values
    ('catalog.rack.view', 'See rack, shelf and bin locations'),
    ('catalog.rack.manage', 'Add, change and deactivate rack locations'),
    ('inventory.adjustment.view', 'See stock adjustments'),
    ('inventory.adjustment.create', 'Record a stock adjustment and cancel your own'),
    ('inventory.adjustment.approve', 'Approve or reject stock adjustments made by someone else');

insert into role_permission (role, permission_code) values
    ('OWNER', 'catalog.rack.view'),
    ('BRANCH_MANAGER', 'catalog.rack.view'),
    ('INVENTORY_MANAGER', 'catalog.rack.view'),
    ('PHARMACIST', 'catalog.rack.view'),
    ('OWNER', 'catalog.rack.manage'),
    ('INVENTORY_MANAGER', 'catalog.rack.manage'),
    ('OWNER', 'inventory.adjustment.view'),
    ('BRANCH_MANAGER', 'inventory.adjustment.view'),
    ('INVENTORY_MANAGER', 'inventory.adjustment.view'),
    ('PHARMACIST', 'inventory.adjustment.view'),
    ('OWNER', 'inventory.adjustment.create'),
    ('BRANCH_MANAGER', 'inventory.adjustment.create'),
    ('INVENTORY_MANAGER', 'inventory.adjustment.create'),
    ('PHARMACIST', 'inventory.adjustment.create'),
    ('OWNER', 'inventory.adjustment.approve'),
    ('BRANCH_MANAGER', 'inventory.adjustment.approve');
