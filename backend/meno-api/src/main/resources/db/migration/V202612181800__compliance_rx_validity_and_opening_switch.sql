-- Two switches for rules whose source is not confirmed (R-59, R-61; confidence C): both ship OFF.
--  * imports.opening_ledger_enabled: the outstanding-bills and ledger-opening-balance imports (R-59).
--  * compliance.rx_validity_enabled / compliance.rx_validity_days: how old a prescription may be for the prescription
--    gate (R-61). No validity period was found in the Drugs Rules, 1945, so no number is assumed as law: the owner
--    turns it on and sets the days.
-- ⚠ Prakalya to confirm all three.

insert into lookup_option (list_code, code, label, sort_order) values
    ('setting_group', 'COMPLIANCE', 'Prescriptions', 5);

insert into setting_definition (key, value_type, list_code, default_value, min_value, max_value, sort_order,
                                label, help, group_code, pattern) values
    ('imports.opening_ledger_enabled', 'BOOLEAN', null, 'false', null, null, 20,
     'Import outstanding bills and ledger opening balances',
     'Offers the Outstanding bills and Ledger opening balances imports on the Data import page. The rules behind them are not confirmed by an accountant yet: check each dry run before approving.',
     'IMPORTS', null),
    ('compliance.rx_validity_enabled', 'BOOLEAN', null, 'false', null, null, 10,
     'Refuse an old prescription at the counter',
     'When on, billing refuses a prescription older than the number of days below. The Drugs Rules do not state a period, so this is your own policy and is off until you set it.',
     'COMPLIANCE', null),
    ('compliance.rx_validity_days', 'INTEGER', null, '180', 1, 3650, 20,
     'Prescription is valid for (days)',
     'Counted from the date written on the prescription. Used only when "Refuse an old prescription" is on.',
     'COMPLIANCE', null);
