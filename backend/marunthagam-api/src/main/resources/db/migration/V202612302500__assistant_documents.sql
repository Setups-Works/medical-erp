-- AIA-12: the owner's SOPs, policies and supplier terms the assistant may search. Only the redacted text is kept, in pieces with
-- their page. Embeddings are plain real[] compared by exact cosine similarity: a business holds a few thousand pieces at most
-- (meno.assistant.documents.*), so no extension beyond core PostgreSQL is needed.
alter table ai_setting add column documents_enabled boolean not null default false;

create function ai_cosine(a real[], b real[]) returns double precision language sql immutable strict parallel safe as
$$ select case when cardinality(a) <> cardinality(b) then null
               else sum(x::double precision * y) / nullif(sqrt(sum(x::double precision * x)) * sqrt(sum(y::double precision * y)), 0) end
     from unnest(a, b) as t(x, y) $$;

create table ai_document (
    id              uuid         primary key,
    tenant_id       uuid         not null references tenant (id),
    title           varchar(120) not null,
    file_name       varchar(200) not null,
    content_hash    varchar(64)  not null,
    pages           integer      not null,
    chunks          integer      not null,
    embedding_model varchar(80),
    created_at      timestamptz  not null,
    created_by      uuid         not null,
    updated_at      timestamptz  not null,
    updated_by      uuid         not null,
    version         bigint       not null default 0,
    constraint ck_ai_document_title check (length(btrim(title)) between 1 and 120),
    constraint ck_ai_document_size check (pages > 0 and chunks > 0),
    constraint uq_ai_document_content unique (tenant_id, content_hash)
);

create table ai_document_chunk (
    id          uuid     primary key,
    tenant_id   uuid     not null references tenant (id),
    document_id uuid     not null references ai_document (id) on delete cascade,
    page        integer  not null,
    seq         integer  not null,
    body        text     not null,
    embedding   real[],
    words       tsvector generated always as (to_tsvector('english', body)) stored,
    constraint ck_ai_chunk_page check (page > 0),
    constraint uq_ai_chunk_seq unique (document_id, seq)
);
create index ix_ai_document_chunk_tenant on ai_document_chunk (tenant_id, document_id);
create index ix_ai_document_chunk_words on ai_document_chunk using gin (words);

alter table ai_document enable row level security;
create policy tenant_isolation on ai_document using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table ai_document_chunk enable row level security;
create policy tenant_isolation on ai_document_chunk using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('assistant.documents.read', 'Let the assistant search the business''s documents when answering'),
    ('assistant.documents.manage', 'Add and remove the documents the assistant may search');
insert into role_permission (role, permission_code) values
    ('OWNER', 'assistant.documents.read'), ('OWNER', 'assistant.documents.manage'),
    ('BRANCH_MANAGER', 'assistant.documents.read'), ('BRANCH_MANAGER', 'assistant.documents.manage'),
    ('ACCOUNTANT', 'assistant.documents.read');
