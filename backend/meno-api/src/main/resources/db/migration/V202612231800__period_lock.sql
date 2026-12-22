-- tenancy: period lock (PLT-23). A company's books can be closed for a date range: nothing is posted into it, nothing is back-dated into it and nothing dated in it is
-- reversed (the check sits where every voucher is written, so a sale, purchase, receipt, payment, return note or cash entry that would post into it is refused and rolls back).
-- A lock is never deleted: an unlock keeps the row with who, when and why, and the audit log records both. ⚠ The rules are the builder's (RESEARCHED_ANSWERS.md, confidence C).
create table period_lock (
    id             uuid         primary key,
    tenant_id      uuid         not null references tenant (id),
    company_id     uuid         not null,
    from_date      date         not null,
    to_date        date         not null,
    status         varchar(10)  not null default 'LOCKED',
    note           varchar(200),
    locked_at      timestamptz  not null,
    locked_by      uuid,
    unlocked_at    timestamptz,
    unlocked_by    uuid,
    unlock_reason  varchar(200),
    created_at     timestamptz  not null,
    created_by     uuid,
    updated_at     timestamptz  not null,
    updated_by     uuid,
    version        bigint       not null default 0,
    constraint fk_period_lock_company foreign key (company_id, tenant_id) references company (id, tenant_id),
    constraint ck_period_lock_range check (to_date >= from_date),
    constraint ck_period_lock_status check (status in ('LOCKED', 'UNLOCKED')),
    constraint ck_period_lock_unlocked check ((status = 'UNLOCKED') = (unlocked_at is not null and unlock_reason is not null)),
    constraint ck_period_lock_note check (note is null or length(btrim(note)) between 1 and 200),
    constraint ck_period_lock_reason check (unlock_reason is null or length(btrim(unlock_reason)) between 3 and 200),
    constraint uq_period_lock_tenant_id unique (id, tenant_id)
);
create index ix_period_lock_company on period_lock (tenant_id, company_id, status, from_date, to_date);
alter table period_lock enable row level security;
create policy tenant_isolation on period_lock using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('tenancy.periodlock.view', 'See which periods of the books are locked'),
    ('tenancy.periodlock.manage', 'Lock a period of the books'),
    ('tenancy.periodlock.unlock', 'Unlock a locked period of the books, with a reason');
insert into role_permission (role, permission_code) values
    ('OWNER', 'tenancy.periodlock.view'), ('OWNER', 'tenancy.periodlock.manage'), ('OWNER', 'tenancy.periodlock.unlock'),
    ('ACCOUNTANT', 'tenancy.periodlock.view'), ('ACCOUNTANT', 'tenancy.periodlock.manage');
