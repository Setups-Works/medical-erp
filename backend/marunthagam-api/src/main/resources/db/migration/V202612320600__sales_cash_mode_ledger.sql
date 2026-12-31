-- sales: payment modes coded CASH settle to the cash ledger. V202612183100 set this only for the modes that existed then;
-- a CASH mode added later kept the column default (BANK_DEFAULT), so its receipts and payments were posted to the bank.
-- New modes now get the right ledger from the application. Vouchers already posted are immutable and are not changed here.
update payment_mode set ledger_system_code = 'CASH' where code = 'CASH' and ledger_system_code = 'BANK_DEFAULT';
