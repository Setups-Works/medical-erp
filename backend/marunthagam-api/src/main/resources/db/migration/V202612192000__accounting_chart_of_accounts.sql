-- accounting: the default chart of accounts of every business (ACX-15, docs/architecture/CHART_OF_ACCOUNTS.md and
-- contracts/reference-data/chart-of-accounts.v1.json, R-63). The definitions are reference data shared by all; each
-- business gets its own copy, which it may rename but never delete.

create table system_ledger_group (
    system_code          varchar(30)  primary key,
    name                 varchar(120) not null,
    parent_code          varchar(30)  references system_ledger_group (system_code),
    nature               varchar(20)  not null,
    affects_gross_profit boolean      not null,
    sort_order           integer      not null,
    constraint ck_system_ledger_group_nature check (nature in ('ASSET', 'LIABILITY', 'EQUITY', 'INCOME', 'EXPENSE'))
);
insert into system_ledger_group (system_code, name, parent_code, nature, affects_gross_profit, sort_order) values
    ('CAPITAL', 'Capital Account', null, 'EQUITY', false, 1),
    ('RESERVES', 'Reserves & Surplus', 'CAPITAL', 'EQUITY', false, 2),
    ('LOANS', 'Loans (Liability)', null, 'LIABILITY', false, 3),
    ('SECURED_LOANS', 'Secured Loans', 'LOANS', 'LIABILITY', false, 4),
    ('UNSECURED_LOANS', 'Unsecured Loans', 'LOANS', 'LIABILITY', false, 5),
    ('CURRENT_LIABILITIES', 'Current Liabilities', null, 'LIABILITY', false, 6),
    ('DUTIES_TAXES', 'Duties & Taxes', 'CURRENT_LIABILITIES', 'LIABILITY', false, 7),
    ('SUNDRY_CREDITORS', 'Sundry Creditors', 'CURRENT_LIABILITIES', 'LIABILITY', false, 8),
    ('PROVISIONS', 'Provisions', 'CURRENT_LIABILITIES', 'LIABILITY', false, 9),
    ('FIXED_ASSETS', 'Fixed Assets', null, 'ASSET', false, 10),
    ('CURRENT_ASSETS', 'Current Assets', null, 'ASSET', false, 11),
    ('CASH_IN_HAND', 'Cash-in-hand', 'CURRENT_ASSETS', 'ASSET', false, 12),
    ('BANK_ACCOUNTS', 'Bank Accounts', 'CURRENT_ASSETS', 'ASSET', false, 13),
    ('SUNDRY_DEBTORS', 'Sundry Debtors', 'CURRENT_ASSETS', 'ASSET', false, 14),
    ('STOCK_IN_HAND', 'Stock-in-hand', 'CURRENT_ASSETS', 'ASSET', false, 15),
    ('INPUT_TAX', 'Input Tax Credit', 'CURRENT_ASSETS', 'ASSET', false, 16),
    ('DEPOSITS', 'Deposits (Asset)', 'CURRENT_ASSETS', 'ASSET', false, 17),
    ('LOANS_ADVANCES', 'Loans & Advances (Asset)', 'CURRENT_ASSETS', 'ASSET', false, 18),
    ('SALES_ACCOUNTS', 'Sales Accounts', null, 'INCOME', true, 19),
    ('DIRECT_INCOMES', 'Direct Incomes', null, 'INCOME', true, 20),
    ('INDIRECT_INCOMES', 'Indirect Incomes', null, 'INCOME', false, 21),
    ('PURCHASE_ACCOUNTS', 'Purchase Accounts', null, 'EXPENSE', true, 22),
    ('DIRECT_EXPENSES', 'Direct Expenses', null, 'EXPENSE', true, 23),
    ('INDIRECT_EXPENSES', 'Indirect Expenses', null, 'EXPENSE', false, 24);

alter table system_ledger add column group_code varchar(30) references system_ledger_group (system_code);

-- The chart calls it INTEREST_RECEIVED; keep one ledger for it, not two.
update system_ledger set system_code = 'INTEREST_RECEIVED' where system_code = 'INTEREST_INCOME';
update ledger_account set system_code = 'INTEREST_RECEIVED' where system_code = 'INTEREST_INCOME';

insert into system_ledger (system_code, name, kind, sort_order, group_code) values
    ('OWNER_CAPITAL', 'Owner''s Capital', 'EQUITY', 10, 'CAPITAL'),
    ('DRAWINGS', 'Drawings', 'EQUITY', 11, 'CAPITAL'),
    ('PROFIT_LOSS', 'Profit & Loss A/c', 'EQUITY', 12, 'RESERVES'),
    ('OUTPUT_CGST', 'Output CGST', 'LIABILITY', 13, 'DUTIES_TAXES'),
    ('OUTPUT_SGST', 'Output SGST', 'LIABILITY', 14, 'DUTIES_TAXES'),
    ('OUTPUT_IGST', 'Output IGST', 'LIABILITY', 15, 'DUTIES_TAXES'),
    ('OUTPUT_CESS', 'Output Cess', 'LIABILITY', 16, 'DUTIES_TAXES'),
    ('TDS_PAYABLE', 'TDS Payable', 'LIABILITY', 17, 'DUTIES_TAXES'),
    ('TCS_PAYABLE', 'TCS Payable', 'LIABILITY', 18, 'DUTIES_TAXES'),
    ('SALARY_PAYABLE', 'Salary Payable', 'LIABILITY', 19, 'PROVISIONS'),
    ('FURNITURE', 'Furniture & Fixtures', 'ASSET', 20, 'FIXED_ASSETS'),
    ('COMPUTERS', 'Computers & Printers', 'ASSET', 21, 'FIXED_ASSETS'),
    ('COLD_STORAGE', 'Refrigerator / Cold Storage', 'ASSET', 22, 'FIXED_ASSETS'),
    ('CASH', 'Cash', 'ASSET', 23, 'CASH_IN_HAND'),
    ('PETTY_CASH', 'Petty Cash', 'ASSET', 24, 'CASH_IN_HAND'),
    ('BANK_DEFAULT', 'Bank Account', 'ASSET', 25, 'BANK_ACCOUNTS'),
    ('CARD_UPI_CLEARING', 'Card / UPI Clearing', 'ASSET', 26, 'BANK_ACCOUNTS'),
    ('CHEQUES_IN_HAND', 'Cheques in Hand (PDC)', 'ASSET', 27, 'CURRENT_ASSETS'),
    ('CLOSING_STOCK', 'Closing Stock', 'ASSET', 28, 'STOCK_IN_HAND'),
    ('INPUT_CGST', 'Input CGST', 'ASSET', 29, 'INPUT_TAX'),
    ('INPUT_SGST', 'Input SGST', 'ASSET', 30, 'INPUT_TAX'),
    ('INPUT_IGST', 'Input IGST', 'ASSET', 31, 'INPUT_TAX'),
    ('INPUT_CESS', 'Input Cess', 'ASSET', 32, 'INPUT_TAX'),
    ('RENT_DEPOSIT', 'Rent Deposit', 'ASSET', 33, 'DEPOSITS'),
    ('SALES', 'Sales', 'INCOME', 34, 'SALES_ACCOUNTS'),
    ('SALES_RETURN', 'Sales Return', 'INCOME', 35, 'SALES_ACCOUNTS'),
    ('PURCHASE', 'Purchase', 'EXPENSE', 36, 'PURCHASE_ACCOUNTS'),
    ('PURCHASE_RETURN', 'Purchase Return', 'EXPENSE', 37, 'PURCHASE_ACCOUNTS'),
    ('FREIGHT_INWARD', 'Freight Inward', 'EXPENSE', 38, 'DIRECT_EXPENSES'),
    ('SCHEME_INCOME', 'Scheme & Claim Income', 'INCOME', 39, 'DIRECT_INCOMES'),
    ('DISCOUNT_RECEIVED', 'Discount Received', 'INCOME', 40, 'INDIRECT_INCOMES'),
    ('INTEREST_RECEIVED', 'Interest Received', 'INCOME', 41, 'INDIRECT_INCOMES'),
    ('OTHER_INCOME', 'Other Income', 'INCOME', 42, 'INDIRECT_INCOMES'),
    ('DISCOUNT_ALLOWED', 'Discount Allowed', 'EXPENSE', 43, 'INDIRECT_EXPENSES'),
    ('ROUND_OFF', 'Round Off', 'EXPENSE', 44, 'INDIRECT_EXPENSES'),
    ('EXPIRY_LOSS', 'Expiry & Breakage Loss', 'EXPENSE', 45, 'INDIRECT_EXPENSES'),
    ('STOCK_ADJUSTMENT', 'Stock Adjustment', 'EXPENSE', 46, 'INDIRECT_EXPENSES'),
    ('RENT', 'Rent', 'EXPENSE', 47, 'INDIRECT_EXPENSES'),
    ('SALARY', 'Salary & Wages', 'EXPENSE', 48, 'INDIRECT_EXPENSES'),
    ('ELECTRICITY', 'Electricity', 'EXPENSE', 49, 'INDIRECT_EXPENSES'),
    ('BANK_CHARGES', 'Bank & Card Charges', 'EXPENSE', 50, 'INDIRECT_EXPENSES'),
    ('DEPRECIATION', 'Depreciation', 'EXPENSE', 51, 'INDIRECT_EXPENSES'),
    ('OFFICE_EXPENSES', 'Office & Shop Expenses', 'EXPENSE', 52, 'INDIRECT_EXPENSES')
on conflict (system_code) do update set group_code = excluded.group_code;

create table ledger_group (
    id                   uuid         primary key,
    tenant_id            uuid         not null references tenant (id),
    system_code          varchar(30),
    name                 varchar(120) not null,
    parent_id            uuid,
    nature               varchar(20)  not null,
    affects_gross_profit boolean      not null,
    sort_order           integer      not null,
    created_at           timestamptz  not null,
    created_by           uuid,
    updated_at           timestamptz  not null,
    updated_by           uuid,
    version              bigint       not null default 0,
    constraint uq_ledger_group_id_tenant unique (id, tenant_id),
    constraint fk_ledger_group_parent foreign key (parent_id, tenant_id) references ledger_group (id, tenant_id),
    constraint ck_ledger_group_name check (name = btrim(name) and char_length(name) >= 1 and name !~ '[[:cntrl:]]'),
    constraint ck_ledger_group_nature check (nature in ('ASSET', 'LIABILITY', 'EQUITY', 'INCOME', 'EXPENSE'))
);
create unique index ux_ledger_group_system_code on ledger_group (tenant_id, system_code) where system_code is not null;
create unique index ux_ledger_group_name on ledger_group (tenant_id, lower(name));
alter table ledger_group enable row level security;
create policy tenant_isolation on ledger_group using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

alter table ledger_account
    add column group_id uuid,
    add constraint fk_ledger_account_group foreign key (group_id, tenant_id) references ledger_group (id, tenant_id);
create index ix_ledger_account_group on ledger_account (tenant_id, group_id);

-- A system group or ledger is renamable, never deletable, and never changes what it is (CHART_OF_ACCOUNTS.md rule 3).
-- Platform maintenance (row-level security bypass) may still erase a business.
create function protect_system_account() returns trigger language plpgsql as $$
begin
    if old.system_code is null or app_rls_bypass() then
        return case when tg_op = 'DELETE' then old else new end;
    end if;
    if tg_op = 'DELETE' then
        raise exception 'a system account cannot be deleted' using errcode = 'check_violation';
    end if;
    if new.system_code is distinct from old.system_code or new.tenant_id <> old.tenant_id then
        raise exception 'a system account keeps its code' using errcode = 'check_violation';
    end if;
    return new;
end $$;
create trigger trg_ledger_account_system before update or delete on ledger_account
    for each row execute function protect_system_account();
create trigger trg_ledger_group_system before update or delete on ledger_group
    for each row execute function protect_system_account();
