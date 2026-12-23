-- RET-01, RET-03: posting of sales and purchase returns.
-- Cess of a returned sale line is its part of the sold line's cess.
alter table sales_return_line
    add column cess numeric(18,4) not null default 0,
    add constraint ck_sales_return_line_cess check (cess >= 0);

-- A credit note raised after the CGST section 34 date gives the money back but no longer reduces the output tax
-- (R-08): it carries no tax and stays out of the GST returns.
alter table sales_credit_note
    add column gst_adjusted boolean not null default true,
    add constraint ck_sales_credit_note_gst_adjusted
        check (gst_adjusted or (cgst_total = 0 and sgst_total = 0 and igst_total = 0 and cess_total = 0));

-- One posted note per return, so a return is never credited twice.
create unique index ux_sales_credit_note_posted_return on sales_credit_note (tenant_id, sales_return_id)
    where sales_return_id is not null and status = 'POSTED';
create unique index ux_purchase_debit_note_posted_return on purchase_debit_note (tenant_id, return_id)
    where return_id is not null and status = 'POSTED';
