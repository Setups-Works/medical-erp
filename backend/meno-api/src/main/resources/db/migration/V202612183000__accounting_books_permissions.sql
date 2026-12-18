-- accounting: who may see the books and add a ledger (ACC-03, ACC-06, ACC-08). Reading the chart, the general ledger
-- and the trial balance is one permission; adding a ledger of your own is another.
insert into permission (code, description) values
    ('accounting.books.view', 'See the chart of accounts, the general ledger and the trial balance'),
    ('accounting.ledger.manage', 'Add a ledger of your own to the chart of accounts');
insert into role_permission (role, permission_code) values
    ('OWNER', 'accounting.books.view'), ('OWNER', 'accounting.ledger.manage'),
    ('ACCOUNTANT', 'accounting.books.view'), ('ACCOUNTANT', 'accounting.ledger.manage'),
    ('AUDITOR', 'accounting.books.view');
