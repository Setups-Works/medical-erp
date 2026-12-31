-- INT-01: a GST provider often wants more than one header (product, GSTIN, user name). Their names are kept here; the values are sealed with the key.
alter table gsp_connection
    add column cancel_url varchar(500),
    add column extra_headers text[] not null default '{}',
    add constraint ck_gsp_cancel_url check (cancel_url is null or cancel_url ~ '^https?://[^[:space:]]+$'),
    add constraint ck_gsp_extra_headers check (cardinality(extra_headers) <= 6);

-- WHS-06: a cancelled e-invoice keeps its IRN (the portal does not take the same number again) and says when and why it was cancelled.
alter table sales_invoice
    add column einvoice_cancelled_at timestamptz,
    add column einvoice_cancelled_by uuid,
    add column einvoice_cancel_code varchar(40),
    add column einvoice_cancel_remark varchar(100),
    add constraint ck_sales_invoice_einvoice_cancel check (
        (einvoice_cancelled_at is null and einvoice_cancel_code is null and einvoice_cancel_remark is null and einvoice_cancelled_by is null)
        or (einvoice_irn is not null and einvoice_cancelled_at is not null and einvoice_cancel_code is not null and length(btrim(einvoice_cancel_remark)) between 1 and 100));

insert into lookup_option (list_code, code, label, sort_order) values
    ('einvoice_cancel_reason', 'DUPLICATE', 'Made twice', 1),
    ('einvoice_cancel_reason', 'DATA_ENTRY', 'Wrong details', 2),
    ('einvoice_cancel_reason', 'ORDER_CANCELLED', 'Order cancelled', 3),
    ('einvoice_cancel_reason', 'OTHER', 'Other', 4);

-- WHS-07: the portal is moving e-way bill numbers from 12 to 14 digits (NIC release notes, 23-11-2026); both are accepted.
alter table eway_bill drop constraint ck_eway_bill_ewb;
alter table eway_bill alter column ewb_no type varchar(14);
alter table eway_bill add constraint ck_eway_bill_ewb check ((status = 'PREPARED' and ewb_no is null and ewb_generated_on is null and valid_until is null)
        or (status = 'GENERATED' and ewb_no ~ '^([0-9]{12}|[0-9]{14})$' and ewb_generated_on is not null and valid_until is not null and valid_until >= ewb_generated_on)
        or (status = 'CANCELLED'));
