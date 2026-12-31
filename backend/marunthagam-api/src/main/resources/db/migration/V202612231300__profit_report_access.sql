-- reporting: the Profit report page (/reports/profit, RPT-06, ANX-01): Owner and Accountant (docs/product/PAGES.md).
-- No schema change.
insert into permission (code, description) values
    ('reporting.profit.view', 'See the profit report: margin on cost and rate differences'),
    ('reporting.profit.export', 'Download the profit report as a file');

insert into role_permission (role, permission_code) values
    ('OWNER', 'reporting.profit.view'),
    ('ACCOUNTANT', 'reporting.profit.view'),
    ('OWNER', 'reporting.profit.export'),
    ('ACCOUNTANT', 'reporting.profit.export');
