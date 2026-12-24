-- reporting: permission for the discount report (RPT-15). No schema change: the report reads the sales_invoice /
-- sales_line tables through sales::api.
--
-- ⚠ Who may see discounts is this task's own choice, from PAGES.md (discount report: OW BM AU); Prakalya (BA) to
-- confirm. The Auditor role is not seeded yet; grant it here when the role is created.

insert into permission (code, description) values
    ('reporting.discount.view', 'See the discount report');

insert into role_permission (role, permission_code) values
    ('OWNER', 'reporting.discount.view'),
    ('BRANCH_MANAGER', 'reporting.discount.view');
