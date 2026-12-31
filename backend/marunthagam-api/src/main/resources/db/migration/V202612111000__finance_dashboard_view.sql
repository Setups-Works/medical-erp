-- Permission for the Financial dashboard (/dashboard/finance, DSH-05). No schema change: it reads posted sales and
-- purchase invoices and party opening balances. PAGES.md says OW AC; the code is the one in ROLES_AND_DASHBOARDS.md.
insert into permission_module (code, label, sort_order) values ('finance', 'Accounts and finance', 14);

insert into permission (code, description) values
    ('finance.reports.view', 'See the financial dashboard');

insert into role_permission (role, permission_code) values
    ('OWNER', 'finance.reports.view'),
    ('ACCOUNTANT', 'finance.reports.view');
