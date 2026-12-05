-- tenancy: Excel import templates (PLT-32, docs/product/FEATURES.md §30, PAGES.md §P).
-- Dropdown option lists come from lookup_option (ADR-0014, rule 13), never hard-coded in application code.

insert into permission (code, description) values
    ('imports.template.view', 'View and download Excel import templates'),
    ('imports.template.validate', 'Validate filled import workbooks and download failed rows');

insert into role_permission (role, permission_code) values
    ('OWNER', 'imports.template.view'),
    ('OWNER', 'imports.template.validate');

insert into lookup_option (list_code, code, label, sort_order) values
    ('import_gst_registration_type', 'REGULAR', 'Regular', 1),
    ('import_gst_registration_type', 'COMPOSITION', 'Composition', 2),
    ('import_gst_registration_type', 'UNREGISTERED', 'Unregistered', 3),
    ('import_gst_registration_type', 'SEZ', 'SEZ', 4),
    ('import_gst_registration_type', 'OVERSEAS', 'Overseas', 5),
    ('drug_schedule', 'OTC', 'OTC (No Rx)', 1),
    ('drug_schedule', 'H', 'Schedule H', 2),
    ('drug_schedule', 'H1', 'Schedule H1', 3),
    ('drug_schedule', 'X', 'Schedule X', 4),
    ('drug_schedule', 'G', 'Schedule G', 5),
    ('drug_schedule', 'NDPS', 'NDPS', 6),
    ('product_department', 'PHARMA', 'Pharma', 1),
    ('product_department', 'OTC', 'OTC', 2),
    ('product_department', 'SURGICAL', 'Surgical', 3),
    ('product_department', 'FMCG', 'FMCG', 4),
    ('product_department', 'COSMETICS', 'Cosmetics', 5),
    ('product_department', 'AYURVEDA', 'Ayurveda', 6),
    ('product_department', 'VETERINARY', 'Veterinary', 7),
    ('product_nature', 'FINISHED_GOODS', 'Finished goods', 1),
    ('product_nature', 'CONSUMABLE', 'Consumable', 2),
    ('product_nature', 'SERVICE', 'Service', 3),
    ('product_nature', 'ASSET', 'Asset', 4),
    ('product_unit', 'STRIP', 'Strip', 1),
    ('product_unit', 'BOX', 'Box', 2),
    ('product_unit', 'BOTTLE', 'Bottle', 3),
    ('product_unit', 'VIAL', 'Vial', 4),
    ('product_unit', 'TUBE', 'Tube', 5),
    ('product_unit', 'SACHET', 'Sachet', 6),
    ('product_unit', 'TABLET', 'Tablet', 7),
    ('product_unit', 'CAPSULE', 'Capsule', 8),
    ('product_unit', 'PCS', 'Pieces', 9),
    ('vendor_type', 'MANUFACTURER', 'Manufacturer', 1),
    ('vendor_type', 'DISTRIBUTOR', 'Distributor', 2),
    ('vendor_type', 'STOCKIST', 'Stockist', 3),
    ('vendor_type', 'CNF_AGENT', 'C&F agent', 4),
    ('vendor_type', 'SUPER_STOCKIST', 'Super stockist', 5),
    ('vendor_type', 'OTHER', 'Other', 6),
    ('customer_type', 'RETAIL', 'Retail (person)', 1),
    ('customer_type', 'RETAILER', 'Retailer (pharmacy)', 2),
    ('customer_type', 'HOSPITAL', 'Hospital', 3),
    ('customer_type', 'CLINIC', 'Clinic', 4),
    ('customer_type', 'INSTITUTION', 'Institution', 5),
    ('customer_type', 'DOCTOR', 'Doctor', 6),
    ('msme_category', 'NOT_APPLICABLE', 'Not applicable', 1),
    ('msme_category', 'MICRO', 'Micro', 2),
    ('msme_category', 'SMALL', 'Small', 3),
    ('msme_category', 'MEDIUM', 'Medium', 4),
    ('rate_tax_mode', 'EXCLUSIVE', 'Exclusive of GST', 1),
    ('rate_tax_mode', 'INCLUSIVE', 'Inclusive of GST', 2),
    ('opening_side', 'DR', 'Debit (Dr)', 1),
    ('opening_side', 'CR', 'Credit (Cr)', 2),
    ('yes_no', 'YES', 'Yes', 1),
    ('yes_no', 'NO', 'No', 2);

create table import_template_job (
    id                uuid          primary key,
    tenant_id         uuid          not null references tenant (id),
    template_code     varchar(40)   not null,
    file_name         varchar(255)  not null,
    total_rows        integer       not null,
    valid_rows        integer       not null,
    failed_rows       integer       not null,
    errors_json       jsonb         not null,
    failed_rows_json  jsonb         not null,
    created_at        timestamptz   not null,
    created_by        uuid,
    updated_at        timestamptz   not null,
    updated_by        uuid,
    version           bigint        not null default 0,
    constraint ck_import_job_template check (template_code in ('ITEMS', 'SUPPLIERS', 'CUSTOMERS', 'OPENING_STOCK')),
    constraint ck_import_job_counts check (total_rows >= 0 and valid_rows >= 0 and failed_rows >= 0 and valid_rows + failed_rows = total_rows)
);

create index ix_import_template_job_tenant on import_template_job (tenant_id, created_at desc);

alter table import_template_job enable row level security;
create policy tenant_isolation on import_template_job
    using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
