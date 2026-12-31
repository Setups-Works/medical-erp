-- POS-15, RET-01: a computer sends sales returns made offline through the same register as its bills. invoice_id then
-- holds the return's id and doc_no its credit note number.
alter table offline_bill add column kind varchar(10) not null default 'BILL';
alter table offline_bill add constraint ck_offline_bill_kind check (kind in ('BILL', 'RETURN'));
