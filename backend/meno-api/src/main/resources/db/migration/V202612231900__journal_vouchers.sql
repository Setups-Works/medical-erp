-- accounting: manual vouchers (ACX-01, /finance/journal): journal, contra (cash <-> bank), receipt and payment vouchers typed by an accountant, with narration templates.
-- The money lines are voucher_entry rows of an ordinary voucher (balanced by the existing deferred trigger); journal_entry is the document around them: number, kind,
-- date, narration, reference, status. A manual voucher is never edited: a mistake is reversed (a mirror voucher) with a reason. The id is made by the client, so a
-- repeated request returns the same voucher. ⚠ The rules are the builder's (RESEARCHED_ANSWERS.md, confidence C).
create table journal_entry (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    branch_id       uuid          not null,
    fy_id           uuid          not null,
    kind            varchar(10)   not null,
    doc_no          varchar(40)   not null,
    voucher_date    date          not null,
    narration       varchar(200)  not null,
    reference       varchar(60),
    amount          numeric(18,4) not null,
    lines           integer       not null,
    status          varchar(10)   not null default 'POSTED',
    reversed_at     timestamptz,
    reversed_by     uuid,
    reverse_reason  varchar(200),
    payload_hash    varchar(64)   not null,
    created_at      timestamptz   not null,
    created_by      uuid,
    updated_at      timestamptz   not null,
    updated_by      uuid,
    version         bigint        not null default 0,
    constraint fk_journal_entry_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint fk_journal_entry_fy foreign key (fy_id, tenant_id) references financial_year (id, tenant_id),
    constraint ck_journal_entry_kind check (kind in ('JOURNAL', 'CONTRA', 'RECEIPT', 'PAYMENT')),
    constraint ck_journal_entry_status check (status in ('POSTED', 'REVERSED')),
    constraint ck_journal_entry_amount check (amount > 0 and amount < 10000000000000),
    constraint ck_journal_entry_lines check (lines >= 2 and lines <= 200),
    constraint ck_journal_entry_narration check (narration = btrim(narration) and char_length(narration) between 1 and 200 and narration !~ '[[:cntrl:]]'),
    constraint ck_journal_entry_reference check (reference is null or (reference = btrim(reference) and char_length(reference) between 1 and 60)),
    constraint ck_journal_entry_reversed check ((status = 'REVERSED') = (reversed_at is not null and reverse_reason is not null)),
    constraint uq_journal_entry_tenant_id unique (id, tenant_id),
    constraint uq_journal_entry_doc_no unique (tenant_id, branch_id, fy_id, doc_no)
);
create index ix_journal_entry_list on journal_entry (tenant_id, voucher_date desc, id desc);
alter table journal_entry enable row level security;
create policy tenant_isolation on journal_entry using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- Narration templates: text a person picks to fill the narration (per voucher kind, or for every kind when kind is null).
create table narration_template (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    kind        varchar(10),
    name        varchar(60)   not null,
    text        varchar(200)  not null,
    is_active   boolean       not null default true,
    created_at  timestamptz   not null,
    created_by  uuid,
    updated_at  timestamptz   not null,
    updated_by  uuid,
    version     bigint        not null default 0,
    constraint ck_narration_template_kind check (kind is null or kind in ('JOURNAL', 'CONTRA', 'RECEIPT', 'PAYMENT')),
    constraint ck_narration_template_name check (name = btrim(name) and char_length(name) between 1 and 60 and name !~ '[[:cntrl:]]'),
    constraint ck_narration_template_text check (text = btrim(text) and char_length(text) between 1 and 200 and text !~ '[[:cntrl:]]')
);
create unique index ux_narration_template_name on narration_template (tenant_id, lower(name));
alter table narration_template enable row level security;
create policy tenant_isolation on narration_template using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into lookup_option (list_code, code, label, sort_order) values
    ('document_type', 'JNL', 'Journal voucher', 42),
    ('document_type', 'CTR', 'Contra voucher', 43),
    ('document_type', 'RVC', 'Receipt voucher', 44),
    ('document_type', 'PVC', 'Payment voucher', 45);

insert into permission (code, description) values
    ('accounting.journal.view', 'See journal, contra, receipt and payment vouchers'),
    ('accounting.journal.manage', 'Post and reverse journal, contra, receipt and payment vouchers and keep narration templates');
insert into role_permission (role, permission_code) values
    ('OWNER', 'accounting.journal.view'), ('OWNER', 'accounting.journal.manage'),
    ('ACCOUNTANT', 'accounting.journal.view'), ('ACCOUNTANT', 'accounting.journal.manage');
