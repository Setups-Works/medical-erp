-- notification: a bill can be sent by SMS (POS-11). The business registers its own DLT template for it under
-- /admin/integrations/sms; the three variables are filled with the customer's name, the bill number and the total.
insert into lookup_option (list_code, code, label, sort_order) values
    ('sms_purpose', 'INVOICE', 'Bill sent to a customer (name, bill number, total)', 4)
on conflict do nothing;
