-- returns / accounting: financial (rate-difference) credit and debit notes without stock (ACC-15, /finance/notes). A credit note to a customer (a row of
-- sales_credit_note) or a debit note to a supplier (a row of purchase_debit_note) raised against a posted invoice for a price difference only: no return, no stock.
-- The GST is worked out at the rates of the original invoice and split CGST + SGST or IGST the way that invoice was. The customer ledger, outstanding and credit
-- list already read sales_credit_note, and the supplier ledger purchase_debit_note, so a rate note counts there at once. A rate note is posted when made; a mistake is
-- cancelled (a mirror voucher), never edited. ⚠ The rules are the builder's (RESEARCHED_ANSWERS.md, confidence C).
alter table sales_credit_note add column rate_difference boolean not null default false;
alter table sales_credit_note add constraint ck_sales_credit_note_rate_diff check (not rate_difference or (sales_return_id is null and sales_invoice_id is not null));
alter table purchase_debit_note add column rate_difference boolean not null default false;
alter table purchase_debit_note add column purchase_invoice_id uuid;
alter table purchase_debit_note add column idempotency_key uuid;
create unique index ux_purchase_debit_note_idempotency on purchase_debit_note (tenant_id, idempotency_key) where idempotency_key is not null;
alter table purchase_debit_note add constraint fk_purchase_debit_note_invoice foreign key (purchase_invoice_id, tenant_id) references purchase_invoice (id, tenant_id);
alter table purchase_debit_note add constraint ck_purchase_debit_note_rate_diff check (not rate_difference or (return_id is null and purchase_invoice_id is not null));

-- A posted note that is later cancelled keeps the time it was posted (a rate note is posted when made and cancelled by a mirror voucher): the posted-at CHECKs
-- now say a POSTED or CANCELLED note may carry it and a DRAFT never does.
alter table sales_credit_note drop constraint ck_sales_credit_note_posted;
alter table sales_credit_note add constraint ck_sales_credit_note_posted check ((status = 'POSTED' and posted_at is not null) or (status = 'CANCELLED') or (status = 'DRAFT' and posted_at is null));
alter table purchase_debit_note drop constraint ck_purchase_debit_note_posted;
alter table purchase_debit_note add constraint ck_purchase_debit_note_posted check ((status = 'POSTED' and posted_at is not null) or (status = 'CANCELLED') or (status = 'DRAFT' and posted_at is null));

-- The GST buckets of a rate note: one line per GST rate of the original invoice.
create table rate_note_line (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    credit_note_id  uuid,
    debit_note_id   uuid,
    line_no         integer       not null,
    gst_rate        numeric(7,4)  not null,
    taxable         numeric(18,4) not null,
    cgst            numeric(18,4) not null default 0,
    sgst            numeric(18,4) not null default 0,
    igst            numeric(18,4) not null default 0,
    created_at      timestamptz   not null,
    created_by      uuid,
    constraint fk_rate_note_line_credit foreign key (credit_note_id, tenant_id) references sales_credit_note (id, tenant_id),
    constraint fk_rate_note_line_debit foreign key (debit_note_id, tenant_id) references purchase_debit_note (id, tenant_id),
    constraint ck_rate_note_line_one check ((credit_note_id is null) <> (debit_note_id is null)),
    constraint ck_rate_note_line_money check (gst_rate >= 0 and taxable > 0 and cgst >= 0 and sgst >= 0 and igst >= 0)
);
create index ix_rate_note_line_credit on rate_note_line (tenant_id, credit_note_id);
create index ix_rate_note_line_debit on rate_note_line (tenant_id, debit_note_id);
alter table rate_note_line enable row level security;
create policy tenant_isolation on rate_note_line using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- Numbers come from the branch's series of these document types (Admin, number series).
insert into lookup_option (list_code, code, label, sort_order) values
    ('document_type', 'RCN', 'Rate-difference credit note', 40),
    ('document_type', 'RDN', 'Rate-difference debit note', 41);

insert into permission (code, description) values
    ('returns.ratenote.view', 'See financial (rate-difference) credit and debit notes'),
    ('returns.ratenote.manage', 'Raise and cancel financial (rate-difference) credit and debit notes');
insert into role_permission (role, permission_code) values
    ('OWNER', 'returns.ratenote.view'), ('OWNER', 'returns.ratenote.manage'),
    ('ACCOUNTANT', 'returns.ratenote.view'), ('ACCOUNTANT', 'returns.ratenote.manage');

-- Posting rules (ACX-17): a rate note is not a return, so its taxable value goes to the discount ledgers, not to Sales Return / Purchase Return.
insert into posting_event (event_code, label, note, sort_order) values
    ('SALES_RATE_NOTE', 'Rate-difference credit note (customer)', null, 10),
    ('PURCHASE_RATE_NOTE', 'Rate-difference debit note (supplier)', null, 11);
insert into posting_role (event_code, role_code, label, allowed_kinds, sort_order) values
    ('SALES_RATE_NOTE', 'DISCOUNT', 'Price difference allowed (taxable value)', 'INCOME,EXPENSE', 1),
    ('SALES_RATE_NOTE', 'OUTPUT_CGST', 'Output CGST reversed', 'LIABILITY', 2),
    ('SALES_RATE_NOTE', 'OUTPUT_SGST', 'Output SGST reversed', 'LIABILITY', 3),
    ('SALES_RATE_NOTE', 'OUTPUT_IGST', 'Output IGST reversed', 'LIABILITY', 4),
    ('PURCHASE_RATE_NOTE', 'DISCOUNT', 'Price difference received (taxable value)', 'INCOME,EXPENSE', 1),
    ('PURCHASE_RATE_NOTE', 'INPUT_CGST', 'Input CGST reversed', 'ASSET', 2),
    ('PURCHASE_RATE_NOTE', 'INPUT_SGST', 'Input SGST reversed', 'ASSET', 3),
    ('PURCHASE_RATE_NOTE', 'INPUT_IGST', 'Input IGST reversed', 'ASSET', 4);
insert into system_posting_rule (event_code, role_code, ledger_system_code, effective_from) values
    ('SALES_RATE_NOTE', 'DISCOUNT', 'DISCOUNT_ALLOWED', date '2000-01-01'),
    ('SALES_RATE_NOTE', 'OUTPUT_CGST', 'OUTPUT_CGST', date '2000-01-01'),
    ('SALES_RATE_NOTE', 'OUTPUT_SGST', 'OUTPUT_SGST', date '2000-01-01'),
    ('SALES_RATE_NOTE', 'OUTPUT_IGST', 'OUTPUT_IGST', date '2000-01-01'),
    ('PURCHASE_RATE_NOTE', 'DISCOUNT', 'DISCOUNT_RECEIVED', date '2000-01-01'),
    ('PURCHASE_RATE_NOTE', 'INPUT_CGST', 'INPUT_CGST', date '2000-01-01'),
    ('PURCHASE_RATE_NOTE', 'INPUT_SGST', 'INPUT_SGST', date '2000-01-01'),
    ('PURCHASE_RATE_NOTE', 'INPUT_IGST', 'INPUT_IGST', date '2000-01-01');
