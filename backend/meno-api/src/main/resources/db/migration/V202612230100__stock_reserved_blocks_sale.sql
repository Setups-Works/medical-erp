-- inventory: stock reservation (INV-17) at the counter. With this setting ON a counter bill may not sell stock that is reserved for a confirmed order, a held
-- bill or a manual hold: it can sell only what is available (on hand - reserved) at the branch. OFF by default (builder's rule, confidence C; RESEARCHED_ANSWERS.md):
-- a held bill's own reservation also counts as reserved, because resuming a held bill into a bill is not built, so switch it on when held bills are not used for the same goods.
insert into setting_definition (key, value_type, list_code, default_value, min_value, max_value, sort_order, label, help, group_code, pattern) values
    ('stock.reserved_blocks_sale', 'BOOLEAN', null, 'false', null, null, 9,
     'Keep reserved stock off the counter', 'A bill can sell only what is not reserved for an order, a held bill or a manual hold. Off by default.', 'STOCK', null);
