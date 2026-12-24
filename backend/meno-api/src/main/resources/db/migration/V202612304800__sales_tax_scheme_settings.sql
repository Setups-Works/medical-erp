-- The new sales invoice page reads these two switches (POS-20, R-11, R-14) but they were never defined, so ticking
-- composition or entering TCS / TDS ended in a server error. Both stay off until the business turns them on.
insert into setting_definition (key, value_type, list_code, default_value, min_value, max_value, sort_order, label, help, group_code) values
    ('taxation.composition.enabled', 'BOOLEAN', null, 'false', null, null, (select coalesce(max(sort_order), 0) + 1 from setting_definition),
     'Composition scheme billing', 'Turn on only if the business is registered under the GST composition scheme: a sales invoice can then be made as a bill of supply, without GST.', 'BILLING'),
    ('taxation.tcs_tds.enabled', 'BOOLEAN', null, 'false', null, null, (select coalesce(max(sort_order), 0) + 2 from setting_definition),
     'TCS and TDS on sales invoices', 'Lets staff record TCS collected on, or TDS the buyer will deduct from, a sales invoice. Ask your accountant whether either applies to you.', 'BILLING');
