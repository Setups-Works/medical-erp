-- Permission for the Purchase dashboard (/purchase, PUR-12). No schema change: purchase orders, goods received notes
-- and supplier payments don't exist yet, so the dashboard reports every tile as "not available".
-- PAGES.md: /purchase is for OW BM IM (owner, branch manager, inventory manager).
insert into permission (code, description) values
    ('purchase.dashboard.view', 'See the purchase dashboard');

insert into role_permission (role, permission_code) values
    ('OWNER', 'purchase.dashboard.view'),
    ('BRANCH_MANAGER', 'purchase.dashboard.view'),
    ('INVENTORY_MANAGER', 'purchase.dashboard.view');
