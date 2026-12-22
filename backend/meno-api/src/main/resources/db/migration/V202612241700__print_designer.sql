-- sales: Print designer (/admin/printing/designer, DOC-05). Per document type a business chooses which fields the printed document shows, its logo, its terms and how many copies a print makes with what
-- each copy says. The document types and their choosable fields are reference data (add a row, not code); a business's choices are print_design (none saved = every default field on, the
-- Settings terms, one copy "Original").
create table print_document_type (
    code       varchar(30) primary key,
    label      varchar(60) not null,
    sort_order integer     not null unique,
    constraint ck_print_document_type_code check (code ~ '^[A-Z][A-Z_]{1,29}$')
);
insert into print_document_type (code, label, sort_order) values ('SALES_INVOICE', 'Sales invoice / bill', 1);

create table print_field (
    doc_type   varchar(30) not null references print_document_type (code),
    code       varchar(30) not null,
    label      varchar(80) not null,
    default_on boolean     not null,
    sort_order integer     not null,
    primary key (doc_type, code),
    constraint ck_print_field_code check (code ~ '^[A-Z][A-Z_]{1,29}$')
);
insert into print_field (doc_type, code, label, default_on, sort_order) values
    ('SALES_INVOICE', 'LOGO', 'Logo', true, 1),
    ('SALES_INVOICE', 'HEADER_LINES', 'Extra header lines', true, 2),
    ('SALES_INVOICE', 'DRUG_LICENCE', 'Drug licence numbers', true, 3),
    ('SALES_INVOICE', 'BATCH_EXPIRY', 'Batch and expiry on each line', true, 4),
    ('SALES_INVOICE', 'MRP', 'MRP column', true, 5),
    ('SALES_INVOICE', 'DISCOUNT', 'Discount column', true, 6),
    ('SALES_INVOICE', 'GST_RATE', 'GST % column', true, 7),
    ('SALES_INVOICE', 'TAX_SUMMARY', 'GST summary by rate', true, 8),
    ('SALES_INVOICE', 'TERMS', 'Terms and conditions', true, 9),
    ('SALES_INVOICE', 'BANK_DETAILS', 'Bank details (wholesale bills)', true, 10),
    ('SALES_INVOICE', 'DECLARATION', 'Declaration', true, 11),
    ('SALES_INVOICE', 'PHARMACIST', 'Pharmacist name and registration', true, 12),
    ('SALES_INVOICE', 'UPI_QR', 'UPI payment QR', true, 13),
    ('SALES_INVOICE', 'VERIFY_QR', 'Verification QR', true, 14);

create table print_design (
    id          uuid         primary key,
    tenant_id   uuid         not null references tenant (id),
    doc_type    varchar(30)  not null references print_document_type (code),
    -- The codes of print_field the document shows.
    fields      jsonb        not null,
    -- Overrides the Settings terms when set.
    terms       varchar(1000),
    copies      smallint     not null default 1,
    -- What each copy says, in order (Original for buyer, Duplicate for transporter...): exactly `copies` entries.
    copy_labels jsonb        not null,
    logo_file_id uuid,
    created_at  timestamptz  not null,
    created_by  uuid,
    updated_at  timestamptz  not null,
    updated_by  uuid,
    version     bigint       not null default 0,
    constraint uq_print_design_tenant_doc unique (tenant_id, doc_type),
    constraint ck_print_design_fields check (jsonb_typeof(fields) = 'array'),
    constraint ck_print_design_terms check (terms is null or length(btrim(terms)) between 1 and 1000),
    constraint ck_print_design_copies check (copies between 1 and 5),
    constraint ck_print_design_labels check (jsonb_typeof(copy_labels) = 'array' and jsonb_array_length(copy_labels) = copies),
    constraint fk_print_design_logo foreign key (logo_file_id, tenant_id) references stored_file (id, tenant_id)
);
alter table print_design enable row level security;
create policy tenant_isolation on print_design using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('sales.printdesign.view', 'See how documents are designed for printing'),
    ('sales.printdesign.manage', 'Choose the fields, logo, terms and copies of printed documents');
insert into role_permission (role, permission_code) values
    ('OWNER', 'sales.printdesign.view'), ('OWNER', 'sales.printdesign.manage'),
    ('BRANCH_MANAGER', 'sales.printdesign.view'), ('BRANCH_MANAGER', 'sales.printdesign.manage');
