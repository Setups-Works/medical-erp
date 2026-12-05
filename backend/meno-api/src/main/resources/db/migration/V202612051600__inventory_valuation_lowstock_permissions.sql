-- permissions of the Low stock (INV-06), Stock valuation (INV-10) and Stock reconciliation (INV-12) pages (ADR-0014).
-- All role grants are the builder's choice, Prakalya to confirm (PAGES.md lists OW BM IM for low stock, OW AC AU for
-- valuation and OW BM IM AU for reconciliation; there is no Auditor role seeded yet, so AU is not granted):
--   inventory.lowstock.view       see medicines at or below their reorder level   OWNER, BRANCH_MANAGER, INVENTORY_MANAGER, PHARMACIST
--   inventory.reorder.manage      set and remove reorder levels                    OWNER, INVENTORY_MANAGER
--   inventory.valuation.view      see stock value as on a date                     OWNER, ACCOUNTANT, INVENTORY_MANAGER
--   inventory.reconciliation.view see stock ledger drift and past runs             OWNER, BRANCH_MANAGER, INVENTORY_MANAGER
--   inventory.reconciliation.run  run the ledger check now                         OWNER, INVENTORY_MANAGER
insert into permission (code, description) values
    ('inventory.lowstock.view', 'See medicines at or below their reorder level'),
    ('inventory.reorder.manage', 'Set and remove reorder levels'),
    ('inventory.valuation.view', 'See stock value as on a date'),
    ('inventory.reconciliation.view', 'See stock ledger drift and past reconciliation runs'),
    ('inventory.reconciliation.run', 'Run the stock ledger check now');

insert into role_permission (role, permission_code) values
    ('OWNER', 'inventory.lowstock.view'),
    ('BRANCH_MANAGER', 'inventory.lowstock.view'),
    ('INVENTORY_MANAGER', 'inventory.lowstock.view'),
    ('PHARMACIST', 'inventory.lowstock.view'),
    ('OWNER', 'inventory.reorder.manage'),
    ('INVENTORY_MANAGER', 'inventory.reorder.manage'),
    ('OWNER', 'inventory.valuation.view'),
    ('ACCOUNTANT', 'inventory.valuation.view'),
    ('INVENTORY_MANAGER', 'inventory.valuation.view'),
    ('OWNER', 'inventory.reconciliation.view'),
    ('BRANCH_MANAGER', 'inventory.reconciliation.view'),
    ('INVENTORY_MANAGER', 'inventory.reconciliation.view'),
    ('OWNER', 'inventory.reconciliation.run'),
    ('INVENTORY_MANAGER', 'inventory.reconciliation.run');
