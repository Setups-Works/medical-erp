-- RPT-21: commission vouchers for salesmen and agents, posted to the books with any TDS.
create table commission_voucher (
    id            uuid          primary key,
    tenant_id     uuid          not null references tenant (id),
    doc_no        integer       not null,
    payee_type    varchar(8)    not null,
    salesman_id   uuid,
    payee_name    varchar(100)  not null,
    voucher_date  date          not null,
    from_date     date          not null,
    to_date       date          not null,
    base_amount   numeric(18,4) not null,
    percent       numeric(5,2)  not null,
    commission    numeric(18,4) not null,
    tds_percent   numeric(5,2)  not null,
    tds_amount    numeric(18,4) not null,
    status        varchar(9)    not null default 'POSTED',
    cancel_reason varchar(200),
    cancelled_at  timestamptz,
    created_at    timestamptz   not null,
    created_by    uuid,
    updated_at    timestamptz   not null,
    updated_by    uuid,
    version       bigint        not null default 0,
    constraint uq_commission_voucher_no unique (tenant_id, doc_no),
    constraint ck_commission_voucher_payee check (payee_type in ('SALESMAN', 'AGENT')
        and ((payee_type = 'SALESMAN') = (salesman_id is not null))),
    constraint ck_commission_voucher_name check (payee_name = btrim(payee_name) and length(payee_name) > 0),
    constraint ck_commission_voucher_period check (from_date <= to_date and to_date <= voucher_date),
    constraint ck_commission_voucher_money check (base_amount > 0 and percent > 0 and percent <= 100
        and commission > 0 and tds_percent >= 0 and tds_amount >= 0 and tds_amount <= commission),
    constraint ck_commission_voucher_status check (status in ('POSTED', 'CANCELLED'))
);
create index ix_commission_voucher_tenant on commission_voucher (tenant_id, voucher_date desc);
alter table commission_voucher enable row level security;
create policy tenant_isolation on commission_voucher using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into system_ledger (system_code, name, kind, sort_order, group_code) values
    ('COMMISSION_EXPENSE', 'Commission on Sales', 'EXPENSE', 91, 'INDIRECT_EXPENSES'),
    ('COMMISSION_PAYABLE', 'Commission Payable', 'LIABILITY', 92, 'PROVISIONS');

insert into permission (code, description) values ('accounting.commission.post', 'Post and cancel commission vouchers');
insert into role_permission (role, permission_code) values
    ('OWNER', 'accounting.commission.post'), ('ACCOUNTANT', 'accounting.commission.post');
