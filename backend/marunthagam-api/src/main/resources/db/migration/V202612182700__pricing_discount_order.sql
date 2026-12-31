-- pricing.discount_order (PRC-05, R-05): which of the scheme % and the trade discount % a purchase line takes first.
-- Both are discounts given before supply and recorded on the invoice, so both come off the taxable value (CGST Act
-- s.15(3)); the order is a commercial convention, not law, so it is the tenant's choice. The default is the one the
-- builder had hard-wired: scheme first. ⚠ Prakalya / the CA to confirm (R-05, confidence B).
insert into lookup_option (list_code, code, label, sort_order) values
    ('discount_order', 'SCHEME_FIRST', 'Scheme % first, then trade discount', 1),
    ('discount_order', 'TRADE_FIRST', 'Trade discount first, then scheme %', 2);
insert into setting_definition (key, value_type, list_code, default_value, min_value, max_value, sort_order,
                                label, help, group_code, pattern) values
    ('pricing.discount_order', 'LIST', 'discount_order', 'SCHEME_FIRST', null, null, 20,
     'Order of scheme % and trade discount',
     'The second percentage is taken off what is left after the first. The taxable value is the same either way; only the printed amounts differ. Used by purchase entry.',
     'PRICING', null);
