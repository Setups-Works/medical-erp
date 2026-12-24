-- tenancy: the Settings home page (/admin, PLT-13). The page is built from data: every setting says what to call it,
-- how to explain it and which group it sits in, and the groups are a platform list, so a later module adds a setting
-- (or a group) in its own migration and the screen picks it up with no code change (VALIDATION_AND_BUSINESS_RULES.md §3).

-- ---------- groups ----------
insert into lookup_option (list_code, code, label, sort_order) values
    ('setting_group', 'STOCK', 'Stock', 1),
    ('setting_group', 'PRICING', 'Pricing and rounding', 2),
    ('setting_group', 'PRINTING', 'Printing', 3);

-- ---------- label, help and group on every definition ----------
alter table setting_definition
    add column label       varchar(120),
    add column help        varchar(300),
    add column group_code  varchar(30);

update setting_definition set label = 'Negative stock', group_code = 'STOCK',
    help = 'What happens when a sale needs more than the stock on hand.'
    where key = 'stock.negative_policy';
update setting_definition set label = 'Sell earliest-expiry batch first', group_code = 'STOCK',
    help = 'Billing picks the batch that expires first (FEFO) unless the operator chooses another.'
    where key = 'stock.fefo_default';
update setting_definition set label = 'Near-expiry warning (days)', group_code = 'STOCK',
    help = 'Stock expiring within this many days is flagged as near expiry.'
    where key = 'stock.near_expiry_days';
update setting_definition set label = 'Round the invoice total to the nearest rupee', group_code = 'PRICING',
    help = 'The difference is shown on the invoice as a round-off line.'
    where key = 'pricing.round_grand_total';
update setting_definition set label = 'Print format (paper size)', group_code = 'PRINTING',
    help = 'The paper the invoice prints on by default.'
    where key = 'invoice.paper_size';

alter table setting_definition
    alter column label set not null,
    alter column group_code set not null,
    add constraint ck_setting_group_code check (group_code ~ '^[A-Z][A-Z_]{0,29}$'),
    add constraint ck_setting_label check (length(btrim(label)) > 0);

-- ---------- new settings ----------
-- ⚠ Defaults below are the BA's to confirm (Prakalya); they are starting values, the owner changes them on the page.
--   * pricing.mrp_inclusive: retail rates are MRP-inclusive, GST is backed out of the price (CALCULATIONS.md §2).
--   * stock.expiry_block_days: INV-04. 0 = block only stock that has already expired; N = stop selling N days early.
--     Upper limit 365 follows near_expiry_days. ⚠ confirm limit and default.
insert into setting_definition (key, value_type, list_code, default_value, min_value, max_value, sort_order,
                                label, help, group_code) values
    ('stock.expiry_block_days', 'INTEGER', null, '0', 0, 365, 4,
     'Stop selling this many days before expiry',
     'Billing refuses a batch this many days before it expires. 0 blocks only stock that has already expired.',
     'STOCK'),
    ('pricing.mrp_inclusive', 'BOOLEAN', null, 'true', null, null, 6,
     'Bill at MRP, tax included',
     'The selling price already contains GST (MRP-inclusive, as retail pharmacies bill). Turn off to add GST on top.',
     'PRICING');

-- Keep the settings of one group together and in a sensible order (sort_order is only used within a group).
update setting_definition set sort_order = 5 where key = 'pricing.round_grand_total';
update setting_definition set sort_order = 7 where key = 'invoice.paper_size';

-- ---------- permissions (ADR-0014) ----------
-- View: the owner, branch managers and the admin role. Manage: owner and admin only (a branch manager reads, never
-- changes, the business-wide rules).
insert into permission (code, description) values
    ('tenancy.settings.view', 'See the business settings (stock, pricing, printing)'),
    ('tenancy.settings.manage', 'Change the business settings (stock, pricing, printing)');

insert into role_permission (role, permission_code) values
    ('OWNER', 'tenancy.settings.view'),
    ('BRANCH_MANAGER', 'tenancy.settings.view'),
    ('ADMIN', 'tenancy.settings.view'),
    ('OWNER', 'tenancy.settings.manage'),
    ('ADMIN', 'tenancy.settings.manage');
