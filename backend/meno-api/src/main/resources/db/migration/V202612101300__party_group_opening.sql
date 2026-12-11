-- party: customer groups (PTY-12) and party opening balances (PTY-10).
-- A group carries the default discount and credit terms of its customers (its price list waits for price lists to
-- exist). The defaults are stored and shown; nothing applies them until billing is built.
-- An opening balance is an amount with its side (DR: they owe us, CR: we owe them) as at the books start date, one
-- line of the opening trial balance (MASTER_FIELDS.md). Per business, as party is; Dr = Cr is checked when books are.
--
-- ⚠ Who may see and change them is this task's own choice, Prakalya to confirm.

create table party_group (
    id            uuid          primary key,
    tenant_id     uuid          not null references tenant (id),
    name          varchar(100)  not null,
    discount_pct  numeric(5,2),
    credit_limit  numeric(18,4),
    credit_days   integer,
    is_active     boolean       not null default true,
    created_at    timestamptz   not null,
    created_by    uuid,
    updated_at    timestamptz   not null,
    updated_by    uuid,
    version       bigint        not null default 0,
    constraint ck_party_group_name check (name = btrim(name) and char_length(name) >= 1 and name !~ '[[:cntrl:]]'),
    constraint ck_party_group_discount check (discount_pct is null or (discount_pct >= 0 and discount_pct <= 100)),
    constraint ck_party_group_limit check (credit_limit is null or (credit_limit >= 0 and credit_limit < 10000000000000)),
    constraint ck_party_group_days check (credit_days is null or (credit_days >= 0 and credit_days <= 365)),
    constraint uq_party_group_tenant_id unique (id, tenant_id)
);
create unique index ux_party_group_name on party_group (tenant_id, lower(name));
alter table party_group enable row level security;
create policy tenant_isolation on party_group using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

alter table party
    add column party_group_id  uuid,
    add column opening_balance numeric(18,4),
    add column opening_side    char(2);
alter table party
    add constraint fk_party_group foreign key (party_group_id, tenant_id) references party_group (id, tenant_id),
    add constraint ck_party_group_customers check (party_group_id is null or party_type in ('CUSTOMER', 'RETAILER')),
    add constraint ck_party_opening check (
        (opening_balance is null) = (opening_side is null)
        and (opening_balance is null
             or (opening_balance > 0 and opening_balance < 10000000000000 and opening_side in ('DR', 'CR')))
    );

insert into permission (code, description) values
    ('party.group.view', 'See customer groups'),
    ('party.group.manage', 'Add and change customer groups and put customers in them'),
    ('party.opening.manage', 'Set a supplier''s or customer''s opening balance');

insert into role_permission (role, permission_code) values
    ('OWNER', 'party.group.view'), ('OWNER', 'party.group.manage'), ('OWNER', 'party.opening.manage'),
    ('BRANCH_MANAGER', 'party.group.view'), ('BRANCH_MANAGER', 'party.group.manage'),
    ('ACCOUNTANT', 'party.group.view'), ('ACCOUNTANT', 'party.opening.manage');
