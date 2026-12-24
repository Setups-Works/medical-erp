-- tenancy: billing preferences (AUT-02, AUT-08, ONBOARDING.md step 8). The configuration step and the Settings page are
-- built from setting_definition, so this migration only adds what the step still lacked: a free-text setting type
-- (invoice header, terms, bank details, UPI ID, declaration) and the pricing / stock / invoice-look settings.
-- Not here on purpose: number series (own table + page, /api/v1/number-series), the discount cap per role (own table,
-- Settings page), logo and signature images (need the files module), WhatsApp / SMS / email sender set-up (ADM-01).

-- TEXT: max_value is the longest allowed text (characters); "pattern" is an optional regular expression the text must
-- match when it is not empty. An empty text is always allowed (the invoice just leaves that part out).
alter table setting_definition
    add column pattern varchar(200);

alter table setting_definition drop constraint ck_setting_type;
alter table setting_definition add constraint ck_setting_type
    check (value_type in ('BOOLEAN', 'INTEGER', 'LIST', 'TEXT'));
alter table setting_definition add constraint ck_setting_text
    check (value_type = 'TEXT' or pattern is null);
alter table setting_definition add constraint ck_setting_text_limit
    check (value_type <> 'TEXT' or (max_value is not null and max_value between 1 and 1000
                                    and char_length(default_value) <= max_value));

-- ⚠ The defaults below are starting values the owner changes in the step; the BA (Prakalya) confirms them.
--   * pricing.loose_sale: loose (strip-broken) sale on by default (CALCULATIONS.md loose sale).
--   * pricing.max_discount_percent: the business-wide cap; 100 = no cap until the owner sets one. Per-role limits are
--     separate (Settings page); "never above MRP" is fixed in the billing engine, not a setting.
--   * stock.low_stock_alerts: on.
--   * invoice.upi_id: the pattern is the UPI VPA rule in VALIDATION_AND_BUSINESS_RULES.md.
insert into setting_definition (key, value_type, list_code, default_value, min_value, max_value, sort_order,
                                label, help, group_code, pattern) values
    ('stock.low_stock_alerts', 'BOOLEAN', null, 'true', null, null, 8,
     'Low-stock alerts', 'Tell me when an item falls to its reorder level.', 'STOCK', null),
    ('pricing.loose_sale', 'BOOLEAN', null, 'true', null, null, 8,
     'Allow loose sale', 'Sell part of a strip or pack (loose tablets, millilitres).', 'PRICING', null),
    ('pricing.max_discount_percent', 'INTEGER', null, '100', 0, 100, 9,
     'Highest discount on a bill (%)', 'No bill discount can go above this. 100 means no cap. A role''s own limit can be lower.',
     'PRICING', null),
    ('invoice.header_lines', 'TEXT', null, '', null, 200, 10,
     'Bill header lines', 'Printed under the shop name, for example a tagline or phone number.', 'PRINTING', null),
    ('invoice.terms', 'TEXT', null, '', null, 500, 11,
     'Terms and conditions', 'Printed at the foot of the bill.', 'PRINTING', null),
    ('invoice.bank_details', 'TEXT', null, '', null, 300, 12,
     'Bank details', 'Printed on wholesale invoices so customers know where to pay.', 'PRINTING', null),
    ('invoice.upi_id', 'TEXT', null, '', null, 100, 13,
     'UPI ID', 'Shown on the bill as a UPI QR code, for example shop@bank.', 'PRINTING',
     '^[a-zA-Z0-9.\-_]{2,256}@[a-zA-Z]{2,64}$'),
    ('invoice.declaration', 'TEXT', null, '', null, 300, 14,
     'Declaration', 'A line of text printed above the signature.', 'PRINTING', null);
