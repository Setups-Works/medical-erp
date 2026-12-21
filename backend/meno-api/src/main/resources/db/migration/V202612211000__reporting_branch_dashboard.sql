-- Branch dashboard and branch comparison (/dashboard/branches, DSH-06, RPT-10, MKT-10). No business table changes: it
-- reads posted sales invoices and the stock ledger. PAGES.md says the page is for the owner only.
insert into permission (code, description) values
    ('reporting.branch.view', 'Compare branches: sales, margin, stock and expiry'),
    ('reporting.branch.export', 'Download the branch comparison');

insert into role_permission (role, permission_code) values
    ('OWNER', 'reporting.branch.view'),
    ('OWNER', 'reporting.branch.export');

-- The report catalogue may now also list a comparison that lives under /dashboard.
alter table report_type drop constraint ck_report_type_route;
alter table report_type add constraint ck_report_type_route check (route ~ '^/(reports|dashboard)(/[a-z0-9-]+)*$');

insert into report_type (code, sort_order, group_label, label, description, route, permission_code,
                         supports_date_range, supports_search) values
    ('BRANCH_COMPARISON', 6, 'Sales', 'Branch comparison', 'Sales, margin, stock and expiry of each branch side by side.', '/dashboard/branches', 'reporting.branch.view', true, false);
