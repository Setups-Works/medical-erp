-- reporting: permission for the sales reports (RPT-02, item-wise sales first). No schema change: the report reads the
-- sales_invoice / sales_line tables through sales::api.
--
-- ⚠ Who may see sales reports is this task's own choice, from PAGES.md (item-wise sales: OW BM IM); Prakalya (BA) to
-- confirm. The Auditor role is not seeded yet; grant it here when the role is created.

insert into permission (code, description) values
    ('reporting.sales.view', 'See sales reports (item-wise sales)');

insert into role_permission (role, permission_code) values
    ('OWNER', 'reporting.sales.view'),
    ('BRANCH_MANAGER', 'reporting.sales.view'),
    ('INVENTORY_MANAGER', 'reporting.sales.view');
