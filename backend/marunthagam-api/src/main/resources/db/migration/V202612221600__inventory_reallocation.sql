-- inventory: stock reallocation suggestions (INV-22, /inventory/reallocation). No new table: suggestions are worked out from the
-- stock balances and the sales in the ledger each time. Creating the transfer uses the stock transfer API (inventory.transfer.manage).
insert into permission (code, description) values
    ('inventory.reallocation.view', 'See suggestions to move non-moving or short-expiry stock to branches that sell it or to the warehouse');
insert into role_permission (role, permission_code)
select r.role, 'inventory.reallocation.view' from (values ('OWNER'), ('BRANCH_MANAGER'), ('INVENTORY_MANAGER')) as r(role);
