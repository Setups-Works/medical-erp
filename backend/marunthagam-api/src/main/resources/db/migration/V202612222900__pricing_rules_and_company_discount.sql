-- pricing: margin-based selling price rules (PRC-03) and company-wise (manufacturer-wise) discount rules (PRC-11), on /wholesale/pricing.
--  * price_rule: on a price list, a rule says how a rate is worked out when the list has no explicit rate for a medicine: MRP less a percent (PTR = MRP - 20%)
--    or cost plus a percent. It applies to every medicine, to one manufacturer's, or to one medicine; the most specific rule wins and an explicit list rate always wins.
--    A rate is never above the MRP.
--  * company_discount_rule: a discount percent for one manufacturer's medicines, for everyone or for customers on one price list (rate level), between dates.
-- Builder's rules (RESEARCHED_ANSWERS.md, confidence C): nothing is applied to a posted document; the rate and discount are defaults that fill a new sales order line.
create table price_rule (
    id             uuid          primary key,
    tenant_id      uuid          not null references tenant (id),
    price_list_id  uuid          not null,
    scope_type     varchar(12)   not null,
    scope_id       uuid,
    kind           varchar(14)   not null,
    pct            numeric(7,4)  not null,
    is_active      boolean       not null default true,
    created_at     timestamptz   not null,
    created_by     uuid,
    updated_at     timestamptz   not null,
    updated_by     uuid,
    version        bigint        not null default 0,
    constraint fk_price_rule_list foreign key (price_list_id, tenant_id) references price_list (id, tenant_id),
    constraint ck_price_rule_scope check (scope_type in ('ALL', 'MANUFACTURER', 'ITEM') and ((scope_type = 'ALL') = (scope_id is null))),
    constraint ck_price_rule_kind check (kind in ('MRP_LESS_PCT', 'COST_PLUS_PCT')),
    constraint ck_price_rule_pct check ((kind = 'MRP_LESS_PCT' and pct >= 0 and pct < 100) or (kind = 'COST_PLUS_PCT' and pct >= 0 and pct <= 1000))
);
create unique index ux_price_rule_scope on price_rule (tenant_id, price_list_id, scope_type, coalesce(scope_id, '00000000-0000-0000-0000-000000000000'::uuid)) where is_active;
create index ix_price_rule_list on price_rule (tenant_id, price_list_id);

create table company_discount_rule (
    id               uuid          primary key,
    tenant_id        uuid          not null references tenant (id),
    manufacturer_id  uuid          not null references manufacturer (id),
    price_list_id    uuid,
    discount_pct     numeric(5,2)  not null,
    valid_from       date          not null,
    valid_to         date,
    is_active        boolean       not null default true,
    created_at       timestamptz   not null,
    created_by       uuid,
    updated_at       timestamptz   not null,
    updated_by       uuid,
    version          bigint        not null default 0,
    constraint fk_company_discount_list foreign key (price_list_id, tenant_id) references price_list (id, tenant_id),
    constraint ck_company_discount_pct check (discount_pct > 0 and discount_pct <= 100),
    constraint ck_company_discount_period check (valid_to is null or valid_to >= valid_from)
);
create index ix_company_discount_lookup on company_discount_rule (tenant_id, manufacturer_id) where is_active;

alter table price_rule enable row level security;
create policy tenant_isolation on price_rule using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table company_discount_rule enable row level security;
create policy tenant_isolation on company_discount_rule using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('pricing.rule.view', 'See margin price rules and company-wise discounts'),
    ('pricing.rule.manage', 'Add and change margin price rules and company-wise discounts');
insert into role_permission (role, permission_code)
select r.role, p.code from (values ('OWNER'), ('BRANCH_MANAGER')) as r(role), (values ('pricing.rule.view'), ('pricing.rule.manage')) as p(code);
insert into role_permission (role, permission_code) values ('ACCOUNTANT', 'pricing.rule.view');
