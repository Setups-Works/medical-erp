-- reporting: permission for batch-wise sales and traceability (RPT-14). No schema change: the report reads the
-- sales_invoice / sales_line tables through sales::api.
--
-- ⚠ Who may trace a batch is this task's own choice, from PAGES.md (batch-wise sales: OW BM IM AU); Prakalya (BA) to
-- confirm. The Auditor role is not seeded yet; grant it here when the role is created.

insert into permission (code, description) values
    ('reporting.batch.view', 'See batch-wise sales and who received a batch');

insert into role_permission (role, permission_code) values
    ('OWNER', 'reporting.batch.view'),
    ('BRANCH_MANAGER', 'reporting.batch.view'),
    ('INVENTORY_MANAGER', 'reporting.batch.view');
