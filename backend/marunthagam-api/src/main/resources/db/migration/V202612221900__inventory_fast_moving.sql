-- inventory: fast-moving stock, ABC ranking and stock flow (ANX-02, /inventory/fast-moving). No table: worked out from the ledger
-- (inventory_movement) each time. Permission only.
insert into permission (code, description) values
    ('inventory.fastmoving.view', 'See the ABC ranking of medicines and the stock flow (it shows what the stock cost)');
insert into role_permission (role, permission_code)
select r.role, 'inventory.fastmoving.view' from (values ('OWNER'), ('BRANCH_MANAGER'), ('INVENTORY_MANAGER')) as r(role);
