-- Exchange on a sales return (POS-12, RET-01). A return settled by EXCHANGE keeps its value as a credit the customer spends on the next bill:
-- a voucher that came from a credit note, not from money. Nothing is sold and no money moves, so it has its own entry kind.
-- The bill that uses it is an ordinary bill: GST on the new goods as usual, GST of the returned goods in the credit note (CGST section 34).
insert into lookup_option (list_code, code, label, sort_order) values ('credit_note_settle_mode', 'EXCHANGE', 'Exchange for other goods', 4);

alter table gift_voucher
    add column sales_credit_note_id uuid,
    add constraint fk_gift_voucher_credit_note foreign key (sales_credit_note_id, tenant_id) references sales_credit_note (id, tenant_id),
    add constraint uq_gift_voucher_credit_note unique (tenant_id, sales_credit_note_id);

alter table gift_voucher_entry drop constraint ck_gift_voucher_entry_kind,
    add constraint ck_gift_voucher_entry_kind check (kind in ('SALE', 'RETURN', 'REDEEM', 'REFUND', 'EXPIRE'));
