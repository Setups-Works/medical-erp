-- party: self-registration links (PTY-33, /masters/parties/invite).
-- Staff create a link for a retailer or customer; the party opens it (no account), fills GSTIN, licences, addresses and
-- contacts, and submits once. The submission waits as PENDING until staff approve it (the party is then created through
-- the normal Add customer path, so every rule of that page applies) or reject it with a reason. Nothing is a party until
-- approval. Only the SHA-256 of the link token is stored; the link itself is shown once when it is made.
-- Rules marked "mine" are the builder's (RESEARCHED_ANSWERS.md).

create table party_registration (
    id              uuid         primary key,
    tenant_id       uuid         not null references tenant (id),
    token_hash      char(64)     not null,
    recipient_name  varchar(200) not null,
    recipient_email varchar(254),
    kind            varchar(50),
    note            varchar(300),
    status          varchar(10)  not null default 'SENT',
    expires_at      timestamptz  not null,
    payload         jsonb,
    submitted_name  varchar(200),
    submitted_gstin varchar(15),
    submitted_at    timestamptz,
    reviewed_at     timestamptz,
    reviewed_by     uuid,
    reject_reason   varchar(200),
    party_id        uuid,
    created_at      timestamptz  not null,
    created_by      uuid,
    updated_at      timestamptz  not null,
    updated_by      uuid,
    version         bigint       not null default 0,
    constraint fk_party_registration_party foreign key (party_id, tenant_id) references party (id, tenant_id),
    constraint ck_party_registration_status check (status in ('SENT', 'PENDING', 'APPROVED', 'REJECTED', 'REVOKED')),
    constraint ck_party_registration_name check (recipient_name = btrim(recipient_name) and char_length(recipient_name) >= 1
        and recipient_name !~ '[[:cntrl:]]'),
    constraint ck_party_registration_email check (recipient_email is null
        or (char_length(recipient_email) <= 254 and recipient_email ~ '^[^@[:space:]]+@[^@[:space:]]+\.[^@[:space:]]+$')),
    constraint ck_party_registration_kind check (kind is null or kind ~ '^[A-Z0-9_]{1,50}$'),
    constraint ck_party_registration_note check (note is null or (char_length(note) <= 300 and note = btrim(note)
        and note !~ '[[:cntrl:]]')),
    constraint ck_party_registration_submitted check ((status in ('PENDING', 'APPROVED', 'REJECTED')) = (payload is not null)
        or status = 'REVOKED'),
    constraint ck_party_registration_approved check ((status = 'APPROVED') = (party_id is not null)),
    constraint ck_party_registration_rejected check ((status = 'REJECTED') = (reject_reason is not null)),
    constraint ck_party_registration_reviewed check ((status in ('APPROVED', 'REJECTED')) = (reviewed_at is not null))
);
-- The public link is looked up by its hash across businesses (before any tenant is known), so it is unique globally.
create unique index ux_party_registration_token on party_registration (token_hash);
create index ix_party_registration_list on party_registration (tenant_id, status, created_at desc);

alter table party_registration enable row level security;
create policy tenant_isolation on party_registration using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- PAGES.md: Party registration links is for OW BM WM (no wholesale-manager role exists yet, so none is granted).
insert into permission (code, description) values
    ('party.registration.view', 'See party registration links and the details parties submitted'),
    ('party.registration.manage', 'Send, revoke, approve or reject party registration links');
insert into role_permission (role, permission_code) values
    ('OWNER', 'party.registration.view'),
    ('OWNER', 'party.registration.manage'),
    ('BRANCH_MANAGER', 'party.registration.view'),
    ('BRANCH_MANAGER', 'party.registration.manage');
