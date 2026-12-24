-- payment: the business's own bank accounts (ADM-02, payment settings). The account number is stored only as an
-- envelope-encrypted value (AES-256-GCM); the database keeps the last four digits for display
-- (VALIDATION_AND_BUSINESS_RULES.md: 9-18 digits, stored encrypted, shown as last 4; IFSC pattern).
-- The number and IFSC never change: a different account is added and the old one switched off. Nothing is deleted.
--
-- ⚠ Who may see and add them is this task's own choice from PAGES.md (payment settings: OW AC); Prakalya (BA) to confirm.

create table bank_account (
    id                   uuid          primary key,
    tenant_id            uuid          not null references tenant (id),
    holder_name          varchar(200)  not null,
    ifsc                 char(11)      not null,
    bank_name            varchar(200)  not null,
    branch_name          varchar(200)  not null,
    account_ciphertext   bytea         not null,
    account_nonce        bytea         not null,
    account_wrapped_key  bytea         not null,
    key_id               varchar(100)  not null,
    account_last4        char(4)       not null,
    is_active            boolean       not null default true,
    created_at           timestamptz   not null,
    created_by           uuid,
    updated_at           timestamptz   not null,
    updated_by           uuid,
    version              bigint        not null default 0,
    constraint ck_bank_account_holder check (holder_name = btrim(holder_name) and char_length(holder_name) >= 1
        and holder_name !~ '[[:cntrl:]]'),
    constraint ck_bank_account_ifsc check (ifsc ~ '^[A-Z]{4}0[A-Z0-9]{6}$'),
    constraint ck_bank_account_bank check (char_length(btrim(bank_name)) >= 1 and bank_name !~ '[[:cntrl:]]'),
    constraint ck_bank_account_branch check (char_length(btrim(branch_name)) >= 1 and branch_name !~ '[[:cntrl:]]'),
    constraint ck_bank_account_last4 check (account_last4 ~ '^[0-9]{4}$')
);
create index ix_bank_account_tenant on bank_account (tenant_id, ifsc, account_last4);

alter table bank_account enable row level security;
create policy tenant_isolation on bank_account using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission_module (code, label, sort_order) values ('payment', 'Payments', 13);

insert into permission (code, description) values
    ('payment.bank.view', 'See the business''s bank accounts (last four digits only)'),
    ('payment.bank.manage', 'Add, rename and switch off the business''s bank accounts');

insert into role_permission (role, permission_code) values
    ('OWNER', 'payment.bank.view'),
    ('OWNER', 'payment.bank.manage'),
    ('ACCOUNTANT', 'payment.bank.view');
