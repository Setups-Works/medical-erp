-- pricing: discount caps for items' categories and parties. Existing role and item caps remain the source of truth.
-- The composition / approval policy is not confirmed, so applying caps is disabled by default.

alter table item_category
    add column max_discount_pct numeric(5,2),
    add constraint ck_item_category_discount_pct
        check (max_discount_pct is null or max_discount_pct between 0 and 100),
    add constraint ck_item_category_discount_kind
        check (kind = 'CATEGORY' or max_discount_pct is null);

alter table party_group
    add column max_discount_pct numeric(5,2),
    add constraint ck_party_group_max_discount
        check (max_discount_pct is null or max_discount_pct between 0 and 100);

alter table party
    add column max_discount_pct numeric(5,2),
    add constraint ck_party_max_discount
        check (max_discount_pct is null or max_discount_pct between 0 and 100);

insert into setting_definition (key, value_type, list_code, default_value, min_value, max_value, sort_order,
                                label, help, group_code, pattern) values
    ('pricing.discount_caps_enabled', 'BOOLEAN', null, 'false', null, null, 10,
     'Enforce configured discount caps',
     'When enabled, the lowest configured item, category, party, customer-group, role or business cap applies. Over-cap discounts require approval.',
     'PRICING', null);

insert into permission (code, description) values
    ('pricing.discount.evaluate', 'Check the applicable discount cap for a sale');
insert into role_permission (role, permission_code)
    select role, 'pricing.discount.evaluate'
      from role_permission
     where permission_code = 'sales.invoice.view' and tenant_id is null
    on conflict do nothing;
