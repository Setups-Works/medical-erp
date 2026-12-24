-- DOC-03: an agent's commission can be on purchases as well as sales. The purchase figure is typed, not computed.
alter table commission_voucher
    add column side varchar(8) not null default 'SALES',
    add constraint ck_commission_voucher_side check (side in ('SALES', 'PURCHASE')
        and (side = 'SALES' or payee_type = 'AGENT'));

insert into system_ledger (system_code, name, kind, sort_order, group_code) values
    ('COMMISSION_PURCHASE', 'Commission on Purchases', 'EXPENSE', 93, 'INDIRECT_EXPENSES');
