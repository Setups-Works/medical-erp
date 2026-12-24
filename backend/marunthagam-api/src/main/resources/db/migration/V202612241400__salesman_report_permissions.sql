-- reporting: the salesman report (WHS-09, /reports/salesmen): each salesman's customers, bills, sales, returns and commission for a period, and its download.
insert into permission (code, description) values
    ('reporting.salesman.view', 'See each salesman''s sales, returns and commission'),
    ('reporting.salesman.export', 'Download the salesman report');
insert into role_permission (role, permission_code) values
    ('OWNER', 'reporting.salesman.view'), ('OWNER', 'reporting.salesman.export'),
    ('BRANCH_MANAGER', 'reporting.salesman.view'), ('BRANCH_MANAGER', 'reporting.salesman.export');
