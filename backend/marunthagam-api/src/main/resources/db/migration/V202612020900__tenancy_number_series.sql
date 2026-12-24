-- tenancy: Number series (/admin/number-series, PLT-05). One series per branch + document type + financial year
-- (+ device later) hands out the document numbers "<prefix>/<FY yy-yy>/<zero-padded sequence>", e.g. AM/26-27/000001.
-- GST Rule 46 (RESEARCHED_ANSWERS.md R-04): a consecutive serial number, at most 16 characters, letters, numerals,
-- hyphen and slash only, unique per financial year. No series are seeded: the owner sets them up on the page.
--
-- Rules marked "mine" are this task's own choices; Prakalya (BA) to confirm:
--   * the 16-character limit is applied to every document type (stricter than the law needs for non-invoices);
--   * the longest number is prefix + '/' + 'yy-yy' (5) + '/' + padding digits, so the check below caps it at 16;
--   * the sequence can never grow past its padding (999999 for padding 6), so a number never gets longer than 16.

-- Targets of the composite foreign keys below (a series can only point at its own tenant's branch / year).
alter table branch add constraint uq_branch_tenant_id unique (id, tenant_id);
alter table financial_year add constraint uq_fy_tenant_id unique (id, tenant_id);

create table number_series (
    id              uuid         primary key,
    tenant_id       uuid         not null references tenant (id),
    branch_id       uuid         not null,
    doc_type        varchar(20)  not null,
    fy_id           uuid         not null,
    -- No device table exists yet (offline device blocks come with the devices step, P4): a plain nullable uuid.
    device_id       uuid,
    prefix          varchar(10)  not null,
    padding         smallint     not null,
    -- The sequence the NEXT document gets. Moved only by the allocator (one atomic UPDATE) or raised on the page.
    next_value      bigint       not null default 1,
    is_active       boolean      not null default true,
    -- Set by the allocator: how many numbers were issued and when the last one was. Prefix and padding are locked
    -- once issued_count > 0 (a printed number must not change shape).
    issued_count    bigint       not null default 0,
    last_issued_at  timestamptz,
    created_at      timestamptz  not null,
    created_by      uuid,
    updated_at      timestamptz  not null,
    updated_by      uuid,
    version         bigint       not null default 0,
    -- Stored upper-case by the service. Rule 46: letters, numerals, hyphen and slash only.
    constraint ck_number_series_prefix check (prefix ~ '^[A-Z0-9/-]{1,10}$'),
    constraint ck_number_series_doc_type check (doc_type ~ '^[A-Z0-9_]{1,20}$'),
    constraint ck_number_series_padding check (padding between 1 and 9),
    -- 1 up to one past the last number the padding can hold (the value after issuing the last one).
    constraint ck_number_series_next check (next_value >= 1 and next_value <= power(10::numeric, padding)),
    -- Rule 46 limit: prefix + '/' + yy-yy (5) + '/' + padding digits <= 16.
    constraint ck_number_series_length check (length(prefix) + 1 + 5 + 1 + padding <= 16),
    constraint ck_number_series_issued check (issued_count >= 0 and (issued_count = 0 or last_issued_at is not null)),
    constraint fk_number_series_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint fk_number_series_fy foreign key (fy_id, tenant_id) references financial_year (id, tenant_id)
);

-- One series per branch + document type + year + device (no device = the branch's own series).
create unique index ux_number_series_scope on number_series
    (tenant_id, branch_id, doc_type, fy_id, coalesce(device_id, '00000000-0000-0000-0000-000000000000'::uuid));
-- Two series never print the same number text in one year (Rule 46: unique per financial year).
create unique index ux_number_series_prefix on number_series (tenant_id, prefix, fy_id);
create index ix_number_series_tenant_branch on number_series (tenant_id, branch_id, is_active);

alter table number_series enable row level security;
create policy tenant_isolation on number_series using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- Document types a series can be made for: the codes FEATURES.md PLT-05 lists. More come with the module that
-- creates that document (its migration adds a row). Platform list, same for every tenant.
insert into lookup_option (list_code, code, label, sort_order) values
    ('document_type', 'INV', 'Sales invoice', 1),
    ('document_type', 'PUR', 'Purchase invoice', 2),
    ('document_type', 'SR', 'Sales return', 3),
    ('document_type', 'PR', 'Purchase return', 4),
    ('document_type', 'CN', 'Credit note', 5),
    ('document_type', 'DN', 'Debit note', 6),
    ('document_type', 'RCPT', 'Receipt', 7);

-- Permission (ADR-0014). The page is for the owner (PAGES.md: OW); reading needs it too.
insert into permission (code, description) values
    ('tenancy.numbering.manage', 'Set up document number series');
insert into role_permission (role, permission_code) values
    ('OWNER', 'tenancy.numbering.manage');
