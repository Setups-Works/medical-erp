-- Banned and recalled drugs (/compliance/banned-drugs, CAT-12 + CMP-06): the list a pharmacy keeps from official CDSCO /
-- gazette notices. Owned by the compliance module. NOTHING IS SEEDED: MENO never ships statutory entries (R-28 still
-- needs Prakalya's confirmation of who maintains the list, block vs warn and matching), so the pharmacist records them.
-- Entries are never edited or deleted: a wrong entry is lifted with a note and entered again. The partial unique index
-- stops the same notice being entered twice while it is active.

create table compliance_banned_drug (
    id           uuid         primary key,
    tenant_id    uuid         not null references tenant (id),
    kind         varchar(10)  not null,
    title        varchar(200) not null,
    item_id      uuid,
    batch_no     varchar(40),
    reference_no varchar(100) not null,
    notified_on  date         not null,
    source_note  varchar(300),
    reason       varchar(300),
    status       varchar(10)  not null default 'ACTIVE',
    lifted_on    date,
    lifted_note  varchar(200),
    idempotency_key uuid,
    created_at   timestamptz  not null,
    created_by   uuid,
    updated_at   timestamptz  not null,
    updated_by   uuid,
    version      bigint       not null default 0,
    constraint ck_banned_drug_kind check (kind in ('BANNED', 'RECALLED')),
    constraint ck_banned_drug_status check (status in ('ACTIVE', 'LIFTED')),
    constraint ck_banned_drug_title check (title = btrim(title) and length(title) between 1 and 200
        and title !~ '[[:cntrl:]]'),
    constraint ck_banned_drug_batch check (batch_no is null
        or (batch_no = btrim(batch_no) and length(batch_no) between 1 and 40 and batch_no !~ '[[:cntrl:]]')),
    -- Only a recall names a batch (a ban covers the medicine as a whole).
    constraint ck_banned_drug_batch_recall check (batch_no is null or kind = 'RECALLED'),
    constraint ck_banned_drug_reference check (reference_no = btrim(reference_no)
        and length(reference_no) between 1 and 100 and reference_no !~ '[[:cntrl:]]'),
    constraint ck_banned_drug_source check (source_note is null
        or (source_note = btrim(source_note) and length(source_note) between 1 and 300
            and source_note !~ '[[:cntrl:]]')),
    constraint ck_banned_drug_reason check (reason is null
        or (reason = btrim(reason) and length(reason) between 1 and 300 and reason !~ '[[:cntrl:]]')),
    constraint ck_banned_drug_lifted_note check (lifted_note is null
        or (lifted_note = btrim(lifted_note) and length(lifted_note) between 1 and 200
            and lifted_note !~ '[[:cntrl:]]')),
    constraint ck_banned_drug_lifted check ((status = 'LIFTED') = (lifted_on is not null)),
    constraint ck_banned_drug_lifted_note_only check (lifted_note is null or status = 'LIFTED'),
    constraint ck_banned_drug_lift_date check (lifted_on is null or lifted_on >= notified_on),
    constraint uq_banned_drug_tenant_id unique (id, tenant_id),
    constraint fk_banned_drug_item foreign key (item_id, tenant_id) references item (id, tenant_id)
);

-- The same notice once while active; after it is lifted the same text may be entered again (wrong entry corrected).
create unique index ux_banned_drug_active_notice
    on compliance_banned_drug (tenant_id, kind, lower(title), coalesce(batch_no, ''), lower(reference_no))
    where status = 'ACTIVE';
-- A retried create with the same Idempotency-Key returns the first entry.
create unique index ux_banned_drug_idempotency on compliance_banned_drug (tenant_id, idempotency_key)
    where idempotency_key is not null;
create index ix_banned_drug_tenant_status on compliance_banned_drug (tenant_id, status, kind, notified_on desc, id);
create index ix_banned_drug_tenant_item on compliance_banned_drug (tenant_id, item_id, status) where item_id is not null;

alter table compliance_banned_drug enable row level security;
create policy tenant_isolation on compliance_banned_drug using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- PAGES.md lists OW PH AU; there is no AUDITOR role yet, so owner and pharmacist get both. Auditor gets view when the
-- role exists.
insert into permission (code, description) values
    ('compliance.banned.view', 'See the banned and recalled drug list'),
    ('compliance.banned.manage', 'Record and lift banned and recalled drug entries');
insert into role_permission (role, permission_code) values
    ('OWNER', 'compliance.banned.view'),
    ('OWNER', 'compliance.banned.manage'),
    ('PHARMACIST', 'compliance.banned.view'),
    ('PHARMACIST', 'compliance.banned.manage');
