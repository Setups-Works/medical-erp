-- accounting: income-tax overview (ACX-10, /dashboard/income-tax). MENO shows the books' turnover and profit and works out how much
-- of the person's own tax estimate falls due by each advance-tax date. It never works out the tax itself (RESEARCHED_ANSWERS R-37).

-- Platform reference data: the rule for tax years that start on or after effective_from.
create table advance_tax_rule (
    effective_from   date          primary key,
    year_start_month smallint      not null,
    minimum_tax      numeric(18,4) not null,
    law              varchar(120)  not null,
    constraint ck_advance_tax_rule_month check (year_start_month between 1 and 12),
    constraint ck_advance_tax_rule_minimum check (minimum_tax >= 0)
);
create table advance_tax_instalment (
    effective_from     date         not null references advance_tax_rule (effective_from),
    scheme             varchar(12)  not null,
    seq                smallint     not null,
    due_month          smallint     not null,
    due_day            smallint     not null,
    cumulative_percent numeric(5,2) not null,
    primary key (effective_from, scheme, seq),
    constraint ck_advance_tax_instalment_scheme check (scheme in ('REGULAR', 'PRESUMPTIVE')),
    constraint ck_advance_tax_instalment_date check (due_month between 1 and 12 and due_day between 1 and 28),
    constraint ck_advance_tax_instalment_percent check (cumulative_percent > 0 and cumulative_percent <= 100)
);
insert into advance_tax_rule (effective_from, year_start_month, minimum_tax, law) values
    ('2016-04-01', 4, 10000, 'Income-tax Act 1961, sections 208 and 211'),
    ('2026-04-01', 4, 10000, 'Income-tax Act 2025, sections 404 and 408');
insert into advance_tax_instalment (effective_from, scheme, seq, due_month, due_day, cumulative_percent)
    select r.effective_from, i.scheme, i.seq, i.due_month, i.due_day, i.pct
      from advance_tax_rule r cross join (values
        ('REGULAR', 1, 6, 15, 15), ('REGULAR', 2, 9, 15, 45), ('REGULAR', 3, 12, 15, 75), ('REGULAR', 4, 3, 15, 100),
        ('PRESUMPTIVE', 1, 3, 15, 100)) as i (scheme, seq, due_month, due_day, pct);

-- The taxpayer is the PAN, not the shop or the GST registration. Typed by the owner or their accountant.
create table advance_tax_plan (
    id            uuid          primary key,
    tenant_id     uuid          not null references tenant (id),
    pan           char(10)      not null,
    tax_year      smallint      not null,
    scheme        varchar(12)   not null,
    estimated_tax numeric(18,4) not null,
    tax_deducted  numeric(18,4) not null default 0,
    created_at    timestamptz   not null,
    created_by    uuid,
    updated_at    timestamptz   not null,
    updated_by    uuid,
    version       bigint        not null default 0,
    constraint uq_advance_tax_plan unique (tenant_id, pan, tax_year),
    constraint ck_advance_tax_plan_pan check (pan ~ '^[A-Z]{5}[0-9]{4}[A-Z]$'),
    constraint ck_advance_tax_plan_year check (tax_year between 2016 and 2100),
    constraint ck_advance_tax_plan_scheme check (scheme in ('REGULAR', 'PRESUMPTIVE')),
    constraint ck_advance_tax_plan_amounts check (estimated_tax >= 0 and tax_deducted >= 0)
);
alter table advance_tax_plan enable row level security;
create policy tenant_isolation on advance_tax_plan using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- What was paid to the government, for this page only: it posts no voucher.
create table advance_tax_payment (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    pan         char(10)      not null,
    tax_year    smallint      not null,
    paid_on     date          not null,
    amount      numeric(18,4) not null,
    challan_no  varchar(40),
    created_at  timestamptz   not null,
    created_by  uuid,
    updated_at  timestamptz   not null,
    updated_by  uuid,
    version     bigint        not null default 0,
    constraint ck_advance_tax_payment_pan check (pan ~ '^[A-Z]{5}[0-9]{4}[A-Z]$'),
    constraint ck_advance_tax_payment_amount check (amount > 0),
    constraint ck_advance_tax_payment_challan check (challan_no is null or challan_no ~ '^[A-Za-z0-9/-]{1,40}$')
);
create index ix_advance_tax_payment on advance_tax_payment (tenant_id, pan, tax_year, paid_on);
alter table advance_tax_payment enable row level security;
create policy tenant_isolation on advance_tax_payment using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('accounting.incometax.view', 'See the income-tax overview: turnover, profit and advance tax'),
    ('accounting.incometax.manage', 'Enter the estimated income tax and record advance tax paid');
insert into role_permission (role, permission_code) values
    ('OWNER', 'accounting.incometax.view'), ('OWNER', 'accounting.incometax.manage'),
    ('ACCOUNTANT', 'accounting.incometax.view'), ('ACCOUNTANT', 'accounting.incometax.manage');

insert into alert_rule_type (code, sort_order, label, description, threshold_unit, min_value, max_value, default_threshold)
    select 'ADVANCE_TAX_DUE', coalesce(max(sort_order), 0) + 1, 'Advance tax due',
           'An advance-tax date is near and part of your estimate is still to be paid.', 'DAYS', 1, 60, 15 from alert_rule_type;
