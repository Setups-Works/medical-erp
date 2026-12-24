-- returns: a retailer's expiry or breakage return (RET-05, /wholesale/claims): two more customer claim types, accepted only
-- when the tenant's return policy says so. The policy is configuration (tenant settings, shown on the Settings page), OFF by
-- default: no source gives a standard window (RESEARCHED_ANSWERS.md R-65, confidence C, Prakalya to confirm).
--   expiry return   accepted when the batch's expiry date is within [claim date - days_after, claim date + days_before]
--   breakage return accepted when the claim is made within `days` of the retailer's bill date
-- A claim stays a record: no stock moves and no credit note is posted.

alter table customer_claim add column invoice_date date;
alter table customer_claim add constraint ck_customer_claim_invoice_date check (invoice_date is null or invoice_date <= doc_date);
alter table customer_claim_line add column expiry_date date;

insert into lookup_option (list_code, code, label, sort_order) values
    ('customer_claim_type', 'EXPIRY_RETURN', 'Expiry return', 4),
    ('customer_claim_type', 'BREAKAGE_RETURN', 'Breakage return', 5);

insert into lookup_option (list_code, code, label, sort_order) values ('setting_group', 'RETURNS', 'Returns and claims', 8);

insert into setting_definition (key, value_type, list_code, default_value, min_value, max_value, sort_order, label, help, group_code)
select k.key, k.type, null, k.dflt, k.lo, k.hi, (select coalesce(max(sort_order), 0) from setting_definition) + k.n, k.label, k.help, 'RETURNS'
  from (values
    ('returns.retailer_expiry.enabled', 1, 'BOOLEAN', 'false', null::integer, null::integer, 'Accept expiry returns from retailers',
     'When on, a retailer''s expiry return can be recorded if the batch expires inside the window below. Off until your return policy is confirmed.'),
    ('returns.retailer_expiry.days_before', 2, 'INTEGER', '90', 0, 365, 'Expiry returns: days before expiry',
     'A batch that expires up to this many days after the claim date is still accepted (near-expiry).'),
    ('returns.retailer_expiry.days_after', 3, 'INTEGER', '90', 0, 365, 'Expiry returns: days after expiry',
     'A batch that expired up to this many days before the claim date is still accepted.'),
    ('returns.retailer_breakage.enabled', 4, 'BOOLEAN', 'false', null, null, 'Accept breakage returns from retailers',
     'When on, a retailer''s breakage return can be recorded within the window below, counted from their bill date. Off until your return policy is confirmed.'),
    ('returns.retailer_breakage.days', 5, 'INTEGER', '7', 1, 90, 'Breakage returns: days from the bill',
     'The claim must be made within this many days of the retailer''s bill date.')
  ) as k(key, n, type, dflt, lo, hi, label, help);
