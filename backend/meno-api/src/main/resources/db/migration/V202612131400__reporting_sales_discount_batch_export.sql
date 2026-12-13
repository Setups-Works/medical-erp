-- reporting: permissions to download the sales, discount and batch-wise sales reports as CSV files (RPT-16; RPT-02,
-- RPT-15, RPT-14). No schema change. Mirrors V202612131000 (purchase exports).
--
-- Who may download is this task's own choice (builder's choice, Prakalya (BA) to confirm): exactly the roles that may
-- see the report (reporting.sales.view / reporting.discount.view / reporting.batch.view). Every download is audited
-- (action EXPORT). The Auditor role is not seeded yet; grant it here when the role is created.

insert into permission (code, description) values
    ('reporting.sales.export', 'Download the sales reports as a file'),
    ('reporting.discount.export', 'Download the discount report as a file'),
    ('reporting.batch.export', 'Download the batch-wise sales report and recall lists as a file');

insert into role_permission (role, permission_code) values
    ('OWNER', 'reporting.sales.export'),
    ('BRANCH_MANAGER', 'reporting.sales.export'),
    ('INVENTORY_MANAGER', 'reporting.sales.export'),
    ('OWNER', 'reporting.discount.export'),
    ('BRANCH_MANAGER', 'reporting.discount.export'),
    ('OWNER', 'reporting.batch.export'),
    ('BRANCH_MANAGER', 'reporting.batch.export'),
    ('INVENTORY_MANAGER', 'reporting.batch.export');
