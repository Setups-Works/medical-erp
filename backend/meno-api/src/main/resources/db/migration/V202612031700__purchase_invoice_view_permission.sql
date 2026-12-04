-- Permission for the Purchase invoices list (/purchase/invoices, PUR-02). No schema change: the table exists
-- (V202612031200) and nothing writes it yet. PAGES.md: OW BM IM AC (owner, branch manager, inventory manager,
-- accountant).
insert into permission (code, description) values
    ('purchase.invoice.view', 'See purchase invoices');

insert into role_permission (role, permission_code) values
    ('OWNER', 'purchase.invoice.view'),
    ('BRANCH_MANAGER', 'purchase.invoice.view'),
    ('INVENTORY_MANAGER', 'purchase.invoice.view'),
    ('ACCOUNTANT', 'purchase.invoice.view');
