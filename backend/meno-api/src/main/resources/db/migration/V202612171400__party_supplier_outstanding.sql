-- party: supplier outstanding (PTY-06 + ACC-09, /masters/suppliers/[id]/outstanding). Read-only: the open bills of one
-- supplier, from posted purchase invoices and debit notes, so there is no new table. PAGES.md: roles OW AC (the ledger
-- page also lets AU in; this payable view does not, so it has its own permission).
-- Payments and payment reminders do not exist yet; the screen says so.
insert into permission (code, description) values
    ('party.outstanding.view', 'See what is still owed to a supplier: open bills and their age');
insert into role_permission (role, permission_code) values
    ('OWNER', 'party.outstanding.view'),
    ('ACCOUNTANT', 'party.outstanding.view');
