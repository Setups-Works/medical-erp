-- sales: the printed wholesale invoice (DOC-07, POS-10), the paper a distributor hands to a retailer.
--  * Everything on the paper about the buyer, the salesman, the due date and what the retailer owes is copied onto the invoice when it is posted
--    (rule 6: a reprint says what the first print said, whatever the masters say later). The lines already carry pack, maker and HSN.
--  * outstanding_total / due_bill_count are the retailer's dues right after this bill was posted, this bill included.
--  * Rows posted before this migration keep nulls: the print then shows the masters of today and leaves the dues out.
alter table sales_invoice
    add column due_date          date,
    add column salesman_id       uuid,
    add column salesman_name     varchar(100),
    add column salesman_mobile   varchar(16),
    add column buyer_code        varchar(30),
    add column buyer_address     varchar(520),
    add column buyer_pincode     varchar(6),
    add column buyer_phone       varchar(10),
    add column buyer_licences    varchar(300),
    add column outstanding_total numeric(18,4),
    add column due_bill_count    integer,
    add constraint fk_sales_invoice_salesman foreign key (salesman_id, tenant_id) references salesman (id, tenant_id),
    add constraint ck_sales_invoice_due_date check (due_date is null or due_date >= doc_date),
    add constraint ck_sales_invoice_salesman check (salesman_id is null or salesman_name is not null),
    add constraint ck_sales_invoice_buyer_pincode check (buyer_pincode is null or buyer_pincode ~ '^[1-9][0-9]{5}$'),
    add constraint ck_sales_invoice_dues check ((outstanding_total is null) = (due_bill_count is null)
        and (due_bill_count is null or due_bill_count >= 0));

insert into print_field (doc_type, code, label, default_on, sort_order) values
    ('SALES_INVOICE', 'PACK', 'Pack column (wholesale A4)', true, 15),
    ('SALES_INVOICE', 'MANUFACTURER', 'Manufacturer column (wholesale A4)', true, 16),
    ('SALES_INVOICE', 'HSN', 'HSN column (wholesale A4)', true, 17),
    ('SALES_INVOICE', 'SALESMAN', 'Sales agent and phone (wholesale)', true, 18),
    ('SALES_INVOICE', 'TRANSPORT', 'Transport, cases and L.R. number (wholesale)', true, 19),
    ('SALES_INVOICE', 'OUTSTANDING', 'Total outstanding and due bills (wholesale)', true, 20),
    ('SALES_INVOICE', 'SIGNATURE', 'Authorised signatory box (wholesale A4)', true, 21);

-- A saved design lists the fields it shows, so the new ones would be off for every business that saved one. Turn them on once.
update print_design
   set fields = fields || '["PACK","MANUFACTURER","HSN","SALESMAN","TRANSPORT","OUTSTANDING","SIGNATURE"]'::jsonb,
       updated_at = now(), version = version + 1
 where doc_type = 'SALES_INVOICE';
