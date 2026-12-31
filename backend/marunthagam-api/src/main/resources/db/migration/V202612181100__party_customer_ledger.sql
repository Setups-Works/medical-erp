-- party: the customer ledger (PTY-06, /masters/customers/[id]/ledger) reads the same permission as the supplier ledger
-- (PAGES.md: OW AC AU for both; no wholesale-manager role exists yet, so none is granted). No new table: it is a
-- statement built from posted sales invoices and posted credit notes. Only the description changes, to say both.
update permission set description = 'See a supplier''s or a customer''s ledger: documents, balance and (suppliers) ageing'
 where code = 'party.ledger.view';
