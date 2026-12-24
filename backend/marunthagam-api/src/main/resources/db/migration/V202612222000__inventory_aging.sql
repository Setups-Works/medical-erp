-- inventory: stock aging by inward date and by expiry bucket (INV-16, /inventory/aging). No table: worked out from the batches and
-- their balances each time. Permission only.
insert into permission (code, description) values
    ('inventory.aging.view', 'See stock aging by inward date and by expiry (it shows what the stock cost)');
insert into role_permission (role, permission_code)
select r.role, 'inventory.aging.view' from (values ('OWNER'), ('BRANCH_MANAGER'), ('INVENTORY_MANAGER'), ('ACCOUNTANT')) as r(role);
