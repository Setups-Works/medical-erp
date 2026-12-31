-- accounting: ledger accounts with their opening balances (PLT-26, AUT-10). The chart of accounts proper (groups,
-- vouchers, books) is built later (ACC-03..10); this table holds the accounts brought in at the start so the opening
-- trial balance can be checked: total Dr must equal total Cr across ledger accounts and party openings.
--
-- ⚠ Builder's choices, Prakalya to confirm: the group list below, who may import (OWNER, ACCOUNTANT), and that an
-- import never changes an account that already exists.

insert into lookup_option (list_code, code, label, sort_order) values
    ('ledger_kind', 'ASSET', 'Asset', 1),
    ('ledger_kind', 'LIABILITY', 'Liability', 2),
    ('ledger_kind', 'EQUITY', 'Capital and reserves', 3),
    ('ledger_kind', 'INCOME', 'Income', 4),
    ('ledger_kind', 'EXPENSE', 'Expense', 5);

create table ledger_account (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    code            varchar(20)   not null,
    name            varchar(120)  not null,
    kind            varchar(20)   not null,
    opening_balance numeric(18,4) not null default 0,
    opening_side    char(2),
    created_at      timestamptz   not null,
    created_by      uuid,
    updated_at      timestamptz   not null,
    updated_by      uuid,
    version         bigint        not null default 0,
    constraint ck_ledger_account_code check (code ~ '^[A-Za-z0-9][A-Za-z0-9._/-]*$'),
    constraint ck_ledger_account_name check (name = btrim(name) and char_length(name) >= 1 and name !~ '[[:cntrl:]]'),
    constraint ck_ledger_account_opening check (
        (opening_balance = 0 and opening_side is null)
        or (opening_balance > 0 and opening_balance < 10000000000000 and opening_side in ('DR', 'CR'))),
    constraint uq_ledger_account_tenant_id unique (id, tenant_id)
);
create unique index ux_ledger_account_code on ledger_account (tenant_id, lower(code));
alter table ledger_account enable row level security;
create policy tenant_isolation on ledger_account using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('accounting.opening.view', 'See the opening balance check (Dr = Cr)'),
    ('accounting.opening.manage', 'Import the opening balances of ledger accounts');
insert into role_permission (role, permission_code) values
    ('OWNER', 'accounting.opening.view'), ('OWNER', 'accounting.opening.manage'),
    ('ACCOUNTANT', 'accounting.opening.view'), ('ACCOUNTANT', 'accounting.opening.manage'),
    ('AUDITOR', 'accounting.opening.view');

insert into import_source_alias (source_code, import_type, column_key, alias) values
    ('marg', 'ledger_openings', 'name', 'Account Name'), ('marg', 'ledger_openings', 'amount', 'Opening Balance'),
    ('tally', 'ledger_openings', 'name', 'Particulars'), ('tally', 'ledger_openings', 'name', 'Ledger Name'),
    ('tally', 'ledger_openings', 'amount', 'Opening Balance'), ('tally', 'ledger_openings', 'kind', 'Under'),
    ('busy', 'ledger_openings', 'name', 'Account Name'), ('busy', 'ledger_openings', 'amount', 'Opening Balance'),
    ('busy', 'ledger_openings', 'kind', 'Group'),
    ('vyapar', 'ledger_openings', 'name', 'Account Name'), ('vyapar', 'ledger_openings', 'amount', 'Opening Balance'),
    ('gofrugal', 'ledger_openings', 'name', 'Ledger Name'), ('gofrugal', 'ledger_openings', 'amount', 'Opening Balance');
