-- GST-07: a bill of supply carries no tax, whichever screen or job wrote it (CGST Act s.10(4), s.32(1)).
alter table sales_invoice
    add constraint ck_sales_invoice_bill_of_supply_no_tax
        check (not bill_of_supply
               or (cgst_total = 0 and sgst_total = 0 and igst_total = 0 and coalesce(cess_total, 0) = 0));
