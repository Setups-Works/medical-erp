-- inventory: Stock & sales statement (/wholesale/stock-sales-statement, WHS-17). A read-only report over the insert-only
-- stock ledger, so no new table: only the two permissions. The statement (and its CSV) needs inventory.statement.view;
-- sending it by email to the company needs inventory.statement.send, because that hands stock and sales figures to
-- somebody outside the business.
insert into permission (code, description) values
    ('inventory.statement.view', 'See the stock and sales statement per company (secondary sales) and download it'),
    ('inventory.statement.send', 'Email the stock and sales statement to the company');
insert into role_permission (role, permission_code) values
    ('OWNER', 'inventory.statement.view'),
    ('OWNER', 'inventory.statement.send'),
    ('BRANCH_MANAGER', 'inventory.statement.view'),
    ('BRANCH_MANAGER', 'inventory.statement.send'),
    ('INVENTORY_MANAGER', 'inventory.statement.view'),
    ('ACCOUNTANT', 'inventory.statement.view');
