-- Permission for the Retail dashboard (/dashboard/retail, DSH-02). No schema change: sales invoices, collections and
-- sales returns don't exist yet, so the dashboard reports every tile as "not available".
-- PAGES.md: /dashboard/retail is for OW BM PH BO (owner, branch manager, pharmacist, billing operator).
-- The permission list groups by the first part of the code, so 'sales' needs its own group.
insert into permission_module (code, label, sort_order)
    select 'sales', 'Sales', coalesce(max(sort_order), 0) + 1 from permission_module;

insert into permission (code, description) values
    ('sales.dashboard.view', 'See the retail dashboard');

insert into role_permission (role, permission_code) values
    ('OWNER', 'sales.dashboard.view'),
    ('BRANCH_MANAGER', 'sales.dashboard.view'),
    ('PHARMACIST', 'sales.dashboard.view'),
    ('BILLING_OPERATOR', 'sales.dashboard.view');
