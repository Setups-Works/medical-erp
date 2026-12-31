-- sales: cash given back to customers is taken out of a counter shift's expected cash (POS-14). A posted sales credit note settled as REFUND, at the shift's
-- branch, inside the shift's window counts as cash paid out (builder's rule, confidence C: RESEARCHED_ANSWERS.md). Frozen at close with the rest of the day-end report.
alter table cash_shift add column cash_refunds numeric(18,4) not null default 0;
alter table cash_shift add constraint ck_cash_shift_refunds check (cash_refunds >= 0);
