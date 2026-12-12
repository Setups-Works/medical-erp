-- PTY-01: the supplier's bank account, for paying them. One per supplier; several accounts and approval of changes are
-- PTY-20. Stored like the business's own accounts (V202612092200): the number only encrypted, last four for display.
-- ⚠ Who may change it (OWNER, ACCOUNTANT) is this task's own choice; Prakalya (BA) to confirm.

create table party_bank_account (
    id                   uuid          primary key,
    tenant_id            uuid          not null references tenant (id),
    party_id             uuid          not null references party (id),
    holder_name          varchar(200)  not null,
    ifsc                 char(11)      not null,
    bank_name            varchar(200)  not null,
    branch_name          varchar(200)  not null,
    account_ciphertext   bytea         not null,
    account_nonce        bytea         not null,
    account_wrapped_key  bytea         not null,
    key_id               varchar(100)  not null,
    account_last4        char(4)       not null,
    created_at           timestamptz   not null,
    created_by           uuid,
    updated_at           timestamptz   not null,
    updated_by           uuid,
    version              bigint        not null default 0,
    constraint uq_party_bank_account_party unique (tenant_id, party_id),
    constraint ck_party_bank_account_holder check (holder_name = btrim(holder_name) and char_length(holder_name) >= 1
        and holder_name !~ '[[:cntrl:]]'),
    constraint ck_party_bank_account_ifsc check (ifsc ~ '^[A-Z]{4}0[A-Z0-9]{6}$'),
    constraint ck_party_bank_account_bank check (char_length(btrim(bank_name)) >= 1 and bank_name !~ '[[:cntrl:]]'),
    constraint ck_party_bank_account_branch check (char_length(btrim(branch_name)) >= 1 and branch_name !~ '[[:cntrl:]]'),
    constraint ck_party_bank_account_last4 check (account_last4 ~ '^[0-9]{4}$')
);

alter table party_bank_account enable row level security;
create policy tenant_isolation on party_bank_account using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('party.bank.manage', 'Add or change a supplier''s bank account');

insert into role_permission (role, permission_code) values
    ('OWNER', 'party.bank.manage'),
    ('ACCOUNTANT', 'party.bank.manage');
