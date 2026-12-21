-- E-invoice facts on a sales invoice (WHS-06 later fills them; the printed bill, POS-10 / DOC-07, shows them when present).
-- GST rule 48(4): a registered person above the notified turnover gets an Invoice Reference Number (IRN) from the
-- government's invoice registration portal (IRP), which also returns an acknowledgement number and date and a signed
-- QR code. MENO prepares and validates e-invoices; it never claims to file them (AGENTS.md rule 15). Nothing writes these
-- columns yet: the IRP adapter is WHS-06. The IRN is a 64-character hexadecimal hash (the e-invoice schema fixes the
-- length at 64; confidence B, RESEARCHED_ANSWERS R-66), so the database refuses anything else, and an IRN never arrives
-- without its signed QR.
alter table sales_invoice
    add column einvoice_irn varchar(64),
    add column einvoice_ack_no varchar(20),
    add column einvoice_ack_at timestamptz,
    add column einvoice_signed_qr text;

alter table sales_invoice
    add constraint ck_sales_invoice_einvoice_irn check (einvoice_irn is null or einvoice_irn ~* '^[0-9a-f]{64}$'),
    add constraint ck_sales_invoice_einvoice_pair check ((einvoice_irn is null) = (einvoice_signed_qr is null)),
    add constraint ck_sales_invoice_einvoice_qr_len check (einvoice_signed_qr is null or length(einvoice_signed_qr) between 1 and 8000),
    add constraint ck_sales_invoice_einvoice_ack check (einvoice_ack_no is null or einvoice_ack_no ~ '^[0-9]{1,20}$');
