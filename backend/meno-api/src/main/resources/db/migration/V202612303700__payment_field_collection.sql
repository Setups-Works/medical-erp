-- payment: field collection on a phone (MOB-03, /wholesale/collect). No new table: a collection is an ordinary customer
-- receipt. A narrower permission than payment.customer.manage: record a receipt against an open invoice, never clear or
-- reverse one. A login without payment.customer.manage is further held to its own salesman's customers and its own receipts.

insert into permission (code, description) values
    ('payment.collection.record', 'Collect money from your own customers: record a receipt and share it (no clearing or reversing)');

insert into role_permission (role, permission_code) values
    ('OWNER', 'payment.collection.record'),
    ('ACCOUNTANT', 'payment.collection.record'),
    ('SALES_REP', 'payment.collection.record');
