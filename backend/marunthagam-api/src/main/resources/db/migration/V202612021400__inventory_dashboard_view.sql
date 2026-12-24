-- Permission for the Inventory dashboard (/dashboard/inventory, DSH-04). No schema change: the inventory module has
-- no tables yet (batch, stock ledger and GRN come later), so the dashboard reports every tile as "not available".
-- PAGES.md: /dashboard/inventory is for OW BM IM (owner, branch manager, inventory manager).
insert into permission (code, description) values
    ('inventory.dashboard.view', 'See the inventory dashboard');

insert into role_permission (role, permission_code) values
    ('OWNER', 'inventory.dashboard.view'),
    ('BRANCH_MANAGER', 'inventory.dashboard.view'),
    ('INVENTORY_MANAGER', 'inventory.dashboard.view');
