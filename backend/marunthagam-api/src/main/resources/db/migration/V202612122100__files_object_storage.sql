-- files: let a stored file live in object storage (any S3-compatible store: Cloudflare R2, Backblaze B2, ...) instead of
-- in this table (Hub #10). A row now has its bytes either here (content) or in the bucket (storage_key), never both.
-- Existing rows keep their bytes here. The key is "<tenant id>/<file id>", so a tenant's objects share one prefix.
-- ⚠ Builder's choice, Nitheesh to confirm: storage_key length 300 and the per-tenant key prefix.
alter table stored_file
    add column storage_key varchar(300),
    alter column content drop not null;

alter table stored_file
    drop constraint ck_stored_file_size,
    add constraint ck_stored_file_size check (size_bytes > 0 and (content is null or size_bytes = octet_length(content))),
    add constraint ck_stored_file_where check ((content is null) <> (storage_key is null)),
    add constraint ck_stored_file_key check (storage_key is null or storage_key like tenant_id::text || '/%'),
    add constraint uq_stored_file_storage_key unique (storage_key);
