-- subscription: the plan catalogue (LIC-01, /platform/plans, docs/architecture/LICENSING.md section 7).
-- Plans are platform data that MENO staff manage; tenants never read them (a licence will snapshot its plan).
-- Limits are columns, not the jsonb of the design note, so each one is a constraint; null = no limit.
-- Bounds and the feature-code pattern are the builder's rules (Prakalya / Nitheesh to confirm).

create table plan (
    id                      uuid          primary key,
    code                    varchar(40)   not null,
    name                    varchar(100)  not null,
    edition                 varchar(10)   not null,
    max_users               integer,
    max_branches            integer,
    max_devices             integer,
    max_invoices_per_month  integer,
    features                text[]        not null default '{}',
    duration_months         integer       not null,
    grace_days              integer       not null,
    list_price              numeric(18,4) not null,
    currency                char(3)       not null default 'INR',
    is_active               boolean       not null default true,
    valid_from              date          not null,
    valid_to                date,
    created_at              timestamptz   not null,
    created_by              uuid,
    updated_at              timestamptz   not null,
    updated_by              uuid,
    version                 bigint        not null default 0,
    constraint uq_plan_code unique (code),
    constraint ck_plan_code check (code ~ '^[A-Z][A-Z0-9_]{2,39}$'),
    constraint ck_plan_name check (name = btrim(name) and char_length(name) >= 1 and name !~ '[[:cntrl:]]'),
    constraint ck_plan_edition check (edition in ('RETAIL', 'WHOLESALE', 'BOTH')),
    constraint ck_plan_users check (max_users is null or max_users between 1 and 1000000),
    constraint ck_plan_branches check (max_branches is null or max_branches between 1 and 1000000),
    constraint ck_plan_devices check (max_devices is null or max_devices between 1 and 1000000),
    constraint ck_plan_invoices check (max_invoices_per_month is null or max_invoices_per_month between 1 and 10000000),
    constraint ck_plan_features check (cardinality(features) <= 30),
    constraint ck_plan_duration check (duration_months between 1 and 120),
    constraint ck_plan_grace check (grace_days between 0 and 365),
    constraint ck_plan_price check (list_price >= 0 and list_price < 10000000000),
    constraint ck_plan_currency check (currency ~ '^[A-Z]{3}$'),
    constraint ck_plan_dates check (valid_to is null or valid_to >= valid_from)
);

alter table plan enable row level security;
create policy platform_only on plan using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());

insert into platform_permission (code, label, sort_order) values
    ('platform.plan.manage', 'See and change the plan catalogue', 50);
insert into platform_user_permission (user_id, permission_code)
    select user_id, 'platform.plan.manage' from platform_user_permission
     where permission_code = 'platform.reference.manage';
