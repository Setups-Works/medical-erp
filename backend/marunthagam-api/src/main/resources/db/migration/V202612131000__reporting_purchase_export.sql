-- reporting: permission to download the purchase reports as CSV files (RPT-16, RPT-03). No schema change.
--
-- Who may download is this task's own choice (builder's choice, Prakalya (BA) to confirm): the same people who may
-- see the report (reporting.purchase.view). A download is audited (action EXPORT). The Auditor role is not seeded
-- yet; grant it here when the role is created.

insert into permission (code, description) values
    ('reporting.purchase.export', 'Download the purchase reports as a file');

insert into role_permission (role, permission_code) values
    ('OWNER', 'reporting.purchase.export'),
    ('BRANCH_MANAGER', 'reporting.purchase.export'),
    ('INVENTORY_MANAGER', 'reporting.purchase.export'),
    ('ACCOUNTANT', 'reporting.purchase.export');
