-- accounting: which bank entries the bank has already passed (ACX-08, /finance/bank-book). A voucher is immutable, so the mark is a row of its own: no row = unreconciled.
-- Taking a mark back removes the row (the audit log keeps who and when). Bank reconciliation (ACC-07, statement import) will write the same table.
create table bank_entry_clearance (
    id                uuid         primary key,
    tenant_id         uuid         not null references tenant (id),
    voucher_entry_id  uuid         not null references voucher_entry (id),
    cleared_on        date         not null,
    created_at        timestamptz  not null,
    created_by        uuid,
    updated_at        timestamptz  not null,
    updated_by        uuid,
    version           bigint       not null default 0,
    constraint uq_bank_entry_clearance_entry unique (tenant_id, voucher_entry_id)
);
alter table bank_entry_clearance enable row level security;
create policy tenant_isolation on bank_entry_clearance using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('accounting.bankclear.manage', 'Mark bank entries as cleared by the bank, and take the mark back');
insert into role_permission (role, permission_code) values
    ('OWNER', 'accounting.bankclear.manage'), ('ACCOUNTANT', 'accounting.bankclear.manage');
