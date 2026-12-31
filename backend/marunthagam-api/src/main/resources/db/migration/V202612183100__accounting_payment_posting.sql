-- accounting: a supplier payment posts a voucher (ACC-02 / ACC-04): Dr the supplier's ledger, Cr cash or bank. Which of
-- the two is the payment mode's own setting, not a guess from its name in code: payment_mode.ledger_system_code.
-- ⚠ Builder's choice, a CA to confirm: modes already called CASH settle to the cash ledger, every other mode to the
-- default bank ledger. (The payment-modes master does not edit this column yet; a tenant who wants another bank
-- ledger per mode waits for the books wizard, ACX-11.)
alter table payment_mode
    add column ledger_system_code varchar(30) not null default 'BANK_DEFAULT',
    add constraint ck_payment_mode_ledger check (ledger_system_code ~ '^[A-Z][A-Z0-9_]{0,29}$');
update payment_mode set ledger_system_code = 'CASH' where upper(code) = 'CASH';

insert into system_ledger (system_code, name, kind, sort_order) values
    ('CASH', 'Cash', 'ASSET', 7),
    ('BANK_DEFAULT', 'Bank Account', 'ASSET', 8);
