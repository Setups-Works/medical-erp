-- reporting: staff performance (ANX-08, /reports/staff-performance): sales, bills, average bill, discounts, returns and cancellations by person, salesman, outlet and counter shift, and its download.
insert into permission (code, description) values
    ('reporting.staff.view', 'See staff performance: sales, discounts, returns and cancellations by person, salesman, outlet and counter'),
    ('reporting.staff.export', 'Download the staff performance report');
insert into role_permission (role, permission_code) values
    ('OWNER', 'reporting.staff.view'), ('OWNER', 'reporting.staff.export'),
    ('BRANCH_MANAGER', 'reporting.staff.view'), ('BRANCH_MANAGER', 'reporting.staff.export');
