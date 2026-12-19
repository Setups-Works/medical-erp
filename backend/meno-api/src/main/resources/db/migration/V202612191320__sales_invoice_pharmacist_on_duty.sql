-- CMP-04: snapshot the pharmacist on duty on every sales invoice.
-- The pharmacist master is immutable for the invoice: the bill keeps its name and registration number
-- even if the master is later changed or deactivated.
alter table sales_invoice
    add column pharmacist_id uuid,
    add column pharmacist_name varchar(100),
    add column pharmacist_reg_no varchar(40),
    add column pharmacist_council_state char(2);

alter table sales_invoice
    add constraint fk_sales_invoice_pharmacist foreign key (pharmacist_id, tenant_id)
        references pharmacist (id, tenant_id),
    add constraint ck_sales_invoice_pharmacist_snapshot
        check (
            (pharmacist_id is null
             and pharmacist_name is null
             and pharmacist_reg_no is null
             and pharmacist_council_state is null)
            or
            (pharmacist_id is not null
             and length(btrim(pharmacist_name)) between 1 and 100
             and length(btrim(pharmacist_reg_no)) between 1 and 40
             and pharmacist_council_state ~ '^[0-9]{2}$')
        );

create index ix_sales_invoice_pharmacist
    on sales_invoice (tenant_id, pharmacist_id, doc_date desc)
    where pharmacist_id is not null;
