-- inventory: dead / slow-moving stock report (INV-13, /inventory/non-moving). No table: the report is worked out from the stock
-- balances and the sales in the ledger each time. Permission only.
insert into permission (code, description) values
    ('inventory.nonmoving.view', 'See the dead and slow-moving stock report (it shows what the stock cost)');
insert into role_permission (role, permission_code)
select r.role, 'inventory.nonmoving.view' from (values ('OWNER'), ('BRANCH_MANAGER'), ('INVENTORY_MANAGER'), ('ACCOUNTANT')) as r(role);
