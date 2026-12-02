-- files: stored_file, the uploaded files of a tenant (import files today; prescriptions and invoice PDFs later).
--
-- The bytes live in this table (bytea) because every file MENO takes today is small (imports are limited to 5 MB by
-- configuration: meno.imports.max-file-bytes, ceiling meno.files.max-inline-bytes). The module's public interface
-- (files.api.FileStore put / get) hides that, so object storage (MinIO locally, Azure Blob in the cloud) can replace
-- this table's content column later without touching the callers.
--
-- Builder's choice, Prakalya / Nitheesh to confirm: nothing here caps the size; the limit is configuration, so it can
-- change without a migration. The CHECKs only keep the row honest (size matches the bytes, the hash is a hash).
create table stored_file (
    id             uuid          primary key,
    tenant_id      uuid          not null references tenant (id),
    -- What the file is for (IMPORT, later PRESCRIPTION...): upper snake case, set by the owning module.
    purpose        varchar(40)   not null,
    original_name  varchar(255)  not null,
    -- Decided from the bytes (content sniffing), never from the name or the browser's MIME type.
    content_type   varchar(100)  not null,
    size_bytes     bigint        not null,
    sha256         char(64)      not null,
    content        bytea         not null,
    created_at     timestamptz   not null,
    created_by     uuid,
    updated_at     timestamptz   not null,
    updated_by     uuid,
    version        bigint        not null default 0,
    constraint ck_stored_file_purpose check (purpose ~ '^[A-Z][A-Z_]{1,39}$'),
    constraint ck_stored_file_name check (length(btrim(original_name)) between 1 and 255),
    constraint ck_stored_file_type check (content_type ~ '^[a-z]+/[a-z0-9.+-]+$'),
    constraint ck_stored_file_size check (size_bytes > 0 and size_bytes = octet_length(content)),
    constraint ck_stored_file_sha256 check (sha256 ~ '^[0-9a-f]{64}$'),
    -- A later table can point at a file of its own tenant only (composite foreign key).
    constraint uq_stored_file_tenant_id unique (id, tenant_id)
);
create index ix_stored_file_tenant_purpose on stored_file (tenant_id, purpose, created_at desc);

alter table stored_file enable row level security;
create policy tenant_isolation on stored_file using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
