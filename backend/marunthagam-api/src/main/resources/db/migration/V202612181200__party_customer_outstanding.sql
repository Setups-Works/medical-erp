-- party: customer outstanding (PTY-06 + ACC-09, /masters/customers/[id]/outstanding) reads the same permission as the
-- supplier outstanding (PAGES.md: OW AC WM; no wholesale-manager role exists yet, so none is granted). No new table: it
-- is built from posted sales invoices and posted credit notes. Only the description changes, to say both.
update permission set description = 'See what is still owed: a supplier''s open bills or a customer''s open invoices, and their age'
 where code = 'party.outstanding.view';
