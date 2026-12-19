-- files: attachments on any document or master (PLT-24; first user: the supplier's bill on a purchase invoice, PUR-10).
-- One row links a stored file to an owner by type and id. The owning module checks that the owner exists and who may
-- see or change it; this table only keeps the link. Retention per ADM-09 is not built (nothing is deleted by age).
create table document_attachment (
    id          uuid         primary key,
    tenant_id   uuid         not null references tenant (id),
    owner_type  varchar(30)  not null,
    owner_id    uuid         not null,
    file_id     uuid         not null,
    label       varchar(80),
    created_at  timestamptz  not null,
    created_by  uuid,
    updated_at  timestamptz  not null,
    updated_by  uuid,
    version     bigint       not null default 0,
    constraint fk_document_attachment_file foreign key (file_id, tenant_id) references stored_file (id, tenant_id),
    constraint ck_document_attachment_owner check (owner_type ~ '^[A-Z][A-Z_]{0,29}$'),
    constraint ck_document_attachment_label check (label is null or length(btrim(label)) between 1 and 80)
);
create index ix_document_attachment_owner on document_attachment (tenant_id, owner_type, owner_id, created_at);

alter table document_attachment enable row level security;
create policy tenant_isolation on document_attachment using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- Type and size rules are the tenant's own (settings), not code. The store's own ceiling still applies on top.
insert into lookup_option (list_code, code, label, sort_order) values ('setting_group', 'ATTACHMENTS', 'Attachments', 6);
insert into setting_definition (key, value_type, list_code, default_value, min_value, max_value, sort_order,
                                label, help, group_code, pattern) values
    ('attachments.max_mb', 'INTEGER', null, '5', 1, 25, 10, 'Largest attachment (MB)',
     'A bigger file is refused. The server has its own ceiling as well.', 'ATTACHMENTS', null),
    ('attachments.allow_pdf', 'BOOLEAN', null, 'true', null, null, 20, 'Accept PDF files',
     'Scanned supplier bills, licences and delivery proofs often come as PDF.', 'ATTACHMENTS', null),
    ('attachments.allow_images', 'BOOLEAN', null, 'true', null, null, 30, 'Accept photos (JPEG, PNG)',
     'Photos taken with a phone.', 'ATTACHMENTS', null);
