-- V202612222800 put the freight GST and e-invoice settings in the group BILLING without naming it, so the Settings page
-- showed the bare code as the heading. Same pattern as REPORTS (V202612241500): the label and order are data.
insert into lookup_option (list_code, code, label, sort_order) values ('setting_group', 'BILLING', 'Billing and e-invoices', (select coalesce(max(sort_order), 0) + 1 from lookup_option where list_code = 'setting_group'));
