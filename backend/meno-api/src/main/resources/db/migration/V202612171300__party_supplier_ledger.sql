-- party: the supplier ledger (PTY-06, /masters/suppliers/[id]/ledger). Read-only: a statement built from posted
-- purchase invoices and posted purchase debit notes, so there is no new table. PAGES.md: roles OW AC AU.
-- Payments, vouchers and journal entries do not exist yet; the screen says so.
insert into permission (code, description) values
    ('party.ledger.view', 'See a supplier''s ledger: bills, debit notes, balance and ageing');
insert into role_permission (role, permission_code) values
    ('OWNER', 'party.ledger.view'),
    ('ACCOUNTANT', 'party.ledger.view'),
    ('AUDITOR', 'party.ledger.view');
