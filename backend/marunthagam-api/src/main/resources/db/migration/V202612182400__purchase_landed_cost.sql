-- purchase: freight and other charges on a supplier invoice, spread over its lines into the landed cost of each batch
-- (PUR-06). Billed without GST in this build; the charges are part of what the supplier is owed.
alter table purchase_invoice
    add column freight_charge  numeric(18,4) not null default 0,
    add column other_charges   numeric(18,4) not null default 0,
    add constraint ck_purchase_invoice_charges check (freight_charge >= 0 and freight_charge < 10000000000
        and other_charges >= 0 and other_charges < 10000000000);
