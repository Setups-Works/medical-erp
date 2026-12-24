-- PTY-34 / WHS-04: credit rules beyond the amount. Both optional per customer; empty means not checked.
alter table party add column credit_max_open_bills integer;
alter table party add column credit_max_bill_age_days integer;
alter table party add constraint ck_party_credit_max_open_bills
    check (credit_max_open_bills is null or (credit_max_open_bills between 1 and 1000));
alter table party add constraint ck_party_credit_max_bill_age
    check (credit_max_bill_age_days is null or (credit_max_bill_age_days between 1 and 3660));

-- PTY-07, CALCULATIONS.md section 14: whether an overdue bill (older than the credit days) stops the next credit bill.
-- Off by default: the business decides.
insert into setting_definition (key, value_type, list_code, default_value, min_value, max_value, sort_order, label, help, group_code)
values ('credit.block_on_overdue', 'BOOLEAN', null, 'false', null, null,
    (select coalesce(max(sort_order), 0) + 1 from setting_definition), 'Stop credit bills when a bill is overdue',
    'When on, a customer with a bill older than their credit days cannot take another bill on credit without an override.',
    'PARTIES');
