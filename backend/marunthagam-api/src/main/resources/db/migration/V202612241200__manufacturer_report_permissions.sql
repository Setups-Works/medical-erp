-- reporting: manufacturer-wise reports (RPT-20, /reports/manufacturers): sales, returns, stock and expiry by manufacturer, and its download.
insert into permission (code, description) values
    ('reporting.manufacturer.view', 'See sales, returns, stock and expiry by manufacturer'),
    ('reporting.manufacturer.export', 'Download the manufacturer-wise report');
insert into role_permission (role, permission_code) values
    ('OWNER', 'reporting.manufacturer.view'), ('OWNER', 'reporting.manufacturer.export'),
    ('BRANCH_MANAGER', 'reporting.manufacturer.view'), ('BRANCH_MANAGER', 'reporting.manufacturer.export'),
    ('INVENTORY_MANAGER', 'reporting.manufacturer.view'), ('INVENTORY_MANAGER', 'reporting.manufacturer.export');
