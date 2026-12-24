-- accounting: financial year closing and carry-forward (PLT-04, /finance/year-closing). Closing a year that has ended records what carries into the next one
-- (every ledger's balance on the last day, the year's income, expense and net profit, the stock quantity and value on that day), locks the year's dates against posting
-- (the period lock, PLT-23) and marks the year CLOSED. The books are one continuous ledger, so balances and stock carry forward by themselves; the snapshot is the record
-- of what was carried and what the year earned. Reopening needs its own permission and a reason. ⚠ The rules are the builder's (RESEARCHED_ANSWERS.md, confidence C).
create table fy_closing (
    id             uuid          primary key,
    tenant_id      uuid          not null references tenant (id),
    fy_id          uuid          not null,
    status         varchar(10)   not null default 'CLOSED',
    income         numeric(18,4) not null,
    expense        numeric(18,4) not null,
    net_profit     numeric(18,4) not null,
    stock_value    numeric(18,4) not null,
    ledgers        integer       not null,
    lock_id        uuid,
    note           varchar(200),
    closed_at      timestamptz   not null,
    closed_by      uuid,
    reopened_at    timestamptz,
    reopened_by    uuid,
    reopen_reason  varchar(200),
    created_at     timestamptz   not null,
    created_by     uuid,
    updated_at     timestamptz   not null,
    updated_by     uuid,
    version        bigint        not null default 0,
    constraint fk_fy_closing_fy foreign key (fy_id, tenant_id) references financial_year (id, tenant_id),
    constraint ck_fy_closing_status check (status in ('CLOSED', 'REOPENED')),
    constraint ck_fy_closing_reopened check ((status = 'REOPENED') = (reopened_at is not null and reopen_reason is not null)),
    constraint ck_fy_closing_note check (note is null or length(btrim(note)) between 1 and 200),
    constraint ck_fy_closing_reason check (reopen_reason is null or length(btrim(reopen_reason)) between 3 and 200),
    constraint uq_fy_closing_tenant_id unique (id, tenant_id)
);
create unique index ux_fy_closing_open on fy_closing (tenant_id, fy_id) where status = 'CLOSED';

create table fy_closing_ledger (
    id             uuid          primary key,
    tenant_id      uuid          not null references tenant (id),
    closing_id     uuid          not null,
    ledger_id      uuid          not null,
    ledger_name    varchar(120)  not null,
    kind           varchar(20)   not null,
    balance        numeric(18,4) not null,
    year_movement  numeric(18,4) not null,
    constraint fk_fy_closing_ledger_closing foreign key (closing_id, tenant_id) references fy_closing (id, tenant_id)
);
create index ix_fy_closing_ledger on fy_closing_ledger (tenant_id, closing_id);

create table fy_closing_stock (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    closing_id  uuid          not null,
    branch_id   uuid          not null,
    item_id     uuid          not null,
    item_name   varchar(200)  not null,
    qty         numeric(18,4) not null,
    value       numeric(18,4) not null,
    constraint fk_fy_closing_stock_closing foreign key (closing_id, tenant_id) references fy_closing (id, tenant_id),
    constraint ck_fy_closing_stock check (qty > 0 and value >= 0)
);
create index ix_fy_closing_stock on fy_closing_stock (tenant_id, closing_id);

alter table fy_closing enable row level security;
create policy tenant_isolation on fy_closing using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table fy_closing_ledger enable row level security;
create policy tenant_isolation on fy_closing_ledger using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table fy_closing_stock enable row level security;
create policy tenant_isolation on fy_closing_stock using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('accounting.yearclose.view', 'See financial years and their closing'),
    ('accounting.yearclose.manage', 'Start the next financial year and close a financial year that has ended'),
    ('accounting.yearclose.reopen', 'Reopen a closed financial year, with a reason');
insert into role_permission (role, permission_code) values
    ('OWNER', 'accounting.yearclose.view'), ('OWNER', 'accounting.yearclose.manage'), ('OWNER', 'accounting.yearclose.reopen'),
    ('ACCOUNTANT', 'accounting.yearclose.view'), ('ACCOUNTANT', 'accounting.yearclose.manage');
