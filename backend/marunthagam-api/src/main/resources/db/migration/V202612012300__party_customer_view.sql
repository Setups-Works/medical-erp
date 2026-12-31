-- Permission for the Customer list (/masters/customers, PTY-02 / PTY-03). The party table already exists
-- (V202612012200__party_core.sql); customers and retailers are the CUSTOMER and RETAILER party types.
-- PAGES.md: /masters/customers is for OW BM PH BO AC WM. There is no wholesale-manager role in the seed yet,
-- so it is granted to the five roles that exist; the tenant can grant it to custom roles.
insert into permission (code, description) values
    ('party.customer.view', 'See the customer and retailer list and details');

insert into role_permission (role, permission_code) values
    ('OWNER', 'party.customer.view'),
    ('BRANCH_MANAGER', 'party.customer.view'),
    ('PHARMACIST', 'party.customer.view'),
    ('BILLING_OPERATOR', 'party.customer.view'),
    ('ACCOUNTANT', 'party.customer.view');
