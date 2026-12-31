-- sales: cash register (POS-14, /sales/cash-register): the page is open to the accountant as well (PAGES.md: OW BM BO AC), to see the counter's
-- transactions and the day-end report. View only: the accountant does not open or close a shift.
insert into role_permission (role, permission_code) values ('ACCOUNTANT', 'sales.shift.view');
