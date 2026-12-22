-- reporting: the Sales report page (/reports/sales, RPT-02, ANX-06, ANX-07) is for Owner, Branch manager, Accountant
-- and Auditor (docs/product/PAGES.md). No schema change. Its own permissions, so granting the registers to the
-- Accountant and Auditor does not also open the item-wise report (/reports/sales/items: Owner, managers).
insert into permission (code, description) values
    ('reporting.salesregister.view', 'See the sales, POS and sales-return registers and trends'),
    ('reporting.salesregister.export', 'Download the sales registers as a file');

insert into role_permission (role, permission_code) values
    ('OWNER', 'reporting.salesregister.view'),
    ('BRANCH_MANAGER', 'reporting.salesregister.view'),
    ('ACCOUNTANT', 'reporting.salesregister.view'),
    ('AUDITOR', 'reporting.salesregister.view'),
    ('OWNER', 'reporting.salesregister.export'),
    ('BRANCH_MANAGER', 'reporting.salesregister.export'),
    ('ACCOUNTANT', 'reporting.salesregister.export'),
    ('AUDITOR', 'reporting.salesregister.export');
