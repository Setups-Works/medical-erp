-- ACX-06 TDS/TCS sections and deductions, ACX-04 fixed assets, ACX-05 loans. Rates and thresholds are the business's own entries: none are seeded.
create table tax_section (
    id         uuid        primary key,
    tenant_id  uuid        not null references tenant (id),
    kind           varchar(3)    not null check (kind in ('TDS', 'TCS')),
    code           varchar(20)   not null check (code = btrim(code) and code <> ''),
    name           varchar(120)  not null check (btrim(name) <> ''),
    rate_pct       numeric(7,4)  not null check (rate_pct > 0 and rate_pct <= 100),
    threshold      numeric(18,4) not null check (threshold >= 0),
    effective_from date          not null,
    created_at timestamptz not null default now(),
    created_by uuid,
    updated_at timestamptz not null default now(),
    updated_by uuid,
    version    bigint      not null default 0,
    unique (id, tenant_id),
    unique (tenant_id, kind, code, effective_from)
);
create index ix_tax_section_tenant on tax_section (tenant_id);
alter table tax_section enable row level security;
create policy tenant_isolation on tax_section using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

create table tax_deduction (
    id         uuid        primary key,
    tenant_id  uuid        not null references tenant (id),
    section_id  uuid          not null,
    ledger_id   uuid          not null,
    deducted_on date          not null,
    amount      numeric(18,4) not null check (amount > 0),
    tax         numeric(18,4) not null check (tax >= 0),
    created_at timestamptz not null default now(),
    created_by uuid,
    updated_at timestamptz not null default now(),
    updated_by uuid,
    version    bigint      not null default 0,
    unique (id, tenant_id),
    foreign key (section_id, tenant_id) references tax_section (id, tenant_id)
);
create index ix_tax_deduction_tenant on tax_deduction (tenant_id);
alter table tax_deduction enable row level security;
create policy tenant_isolation on tax_deduction using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

create table fixed_asset (
    id         uuid        primary key,
    tenant_id  uuid        not null references tenant (id),
    name          varchar(120)  not null check (btrim(name) <> ''),
    asset_class   varchar(30)   not null check (asset_class in ('FURNITURE', 'COMPUTERS', 'COLD_STORAGE')),
    purchase_date date          not null,
    cost          numeric(18,4) not null check (cost > 0),
    salvage       numeric(18,4) not null check (salvage >= 0),
    method        varchar(3)    not null check (method in ('SLM', 'WDV')),
    rate_pct      numeric(7,4)  not null check (rate_pct > 0 and rate_pct <= 100),
    paid_from     varchar(30)   not null check (paid_from in ('CASH', 'BANK_DEFAULT')),
    check (salvage < cost),
    created_at timestamptz not null default now(),
    created_by uuid,
    updated_at timestamptz not null default now(),
    updated_by uuid,
    version    bigint      not null default 0,
    unique (id, tenant_id)
);
create index ix_fixed_asset_tenant on fixed_asset (tenant_id);
alter table fixed_asset enable row level security;
create policy tenant_isolation on fixed_asset using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

create table fixed_asset_depreciation (
    id         uuid        primary key,
    tenant_id  uuid        not null references tenant (id),
    asset_id uuid          not null,
    fy_year  integer       not null,
    amount   numeric(18,4) not null check (amount > 0),
    created_at timestamptz not null default now(),
    created_by uuid,
    updated_at timestamptz not null default now(),
    updated_by uuid,
    version    bigint      not null default 0,
    unique (id, tenant_id),
    unique (tenant_id, asset_id, fy_year),
    foreign key (asset_id, tenant_id) references fixed_asset (id, tenant_id)
);
create index ix_fixed_asset_depreciation_tenant on fixed_asset_depreciation (tenant_id);
alter table fixed_asset_depreciation enable row level security;
create policy tenant_isolation on fixed_asset_depreciation using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

create table loan (
    id         uuid        primary key,
    tenant_id  uuid        not null references tenant (id),
    lender          varchar(120)  not null check (btrim(lender) <> ''),
    loan_date       date          not null,
    principal       numeric(18,4) not null check (principal > 0),
    annual_rate_pct numeric(7,4)  not null check (annual_rate_pct >= 0 and annual_rate_pct <= 100),
    months          integer       not null check (months between 1 and 360),
    secured         boolean       not null,
    account         varchar(30)   not null check (account in ('CASH', 'BANK_DEFAULT')),
    created_at timestamptz not null default now(),
    created_by uuid,
    updated_at timestamptz not null default now(),
    updated_by uuid,
    version    bigint      not null default 0,
    unique (id, tenant_id)
);
create index ix_loan_tenant on loan (tenant_id);
alter table loan enable row level security;
create policy tenant_isolation on loan using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

create table loan_instalment (
    id         uuid        primary key,
    tenant_id  uuid        not null references tenant (id),
    loan_id   uuid          not null,
    number    integer       not null check (number > 0),
    paid_on   date          not null,
    principal numeric(18,4) not null check (principal >= 0),
    interest  numeric(18,4) not null check (interest >= 0),
    created_at timestamptz not null default now(),
    created_by uuid,
    updated_at timestamptz not null default now(),
    updated_by uuid,
    version    bigint      not null default 0,
    unique (id, tenant_id),
    unique (tenant_id, loan_id, number),
    foreign key (loan_id, tenant_id) references loan (id, tenant_id)
);
create index ix_loan_instalment_tenant on loan_instalment (tenant_id);
alter table loan_instalment enable row level security;
create policy tenant_isolation on loan_instalment using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into system_ledger (system_code, name, kind, sort_order, group_code) values
    ('LOAN_SECURED', 'Secured Loan', 'LIABILITY', 60, 'SECURED_LOANS'),
    ('LOAN_UNSECURED', 'Unsecured Loan', 'LIABILITY', 61, 'UNSECURED_LOANS'),
    ('LOAN_INTEREST', 'Interest on Loans', 'EXPENSE', 62, 'INDIRECT_EXPENSES')
on conflict (system_code) do nothing;
