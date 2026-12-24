-- subscription: issued licence keys and their activation (LIC-03, docs/architecture/LICENSING.md sections 3, 5, 7).
-- `license` is platform data (MENO staff issue keys, LIC-02, not built yet); a business reads only the row bound to it.
-- A key is stored ONLY as HMAC-SHA256(pepper, normalised key) plus its last four characters. The plain key never reaches
-- the database. The plan's edition, limits, features and grace days are copied onto the licence when it is issued, so a
-- later plan edit never changes a sale already made.
-- Builder's rules (Prakalya / Nitheesh to confirm): the status CHECK lets a key be revoked before it is ever used, which
-- the design note's "ISSUED = no tenant" would forbid; one ACTIVE or SUSPENDED licence per business at a time.

create table license (
    id                      uuid          primary key,
    key_hash                bytea         not null,
    key_last4               char(4)       not null,
    plan_id                 uuid          not null references plan (id),
    buyer_name              varchar(200)  not null,
    buyer_gstin             char(15),
    buyer_email             varchar(254),
    buyer_phone             varchar(20),
    edition                 varchar(10)   not null,
    max_users               integer,
    max_branches            integer,
    max_devices             integer,
    max_invoices_per_month  integer,
    features                text[]        not null default '{}',
    grace_days              integer       not null,
    is_trial                boolean       not null default false,
    starts_at               date          not null,
    expires_at              date          not null,
    status                  varchar(10)   not null default 'ISSUED',
    tenant_id               uuid          references tenant (id),
    activated_at            timestamptz,
    activated_by            uuid,
    notes                   varchar(500),
    created_at              timestamptz   not null,
    created_by              uuid,
    updated_at              timestamptz   not null,
    updated_by              uuid,
    version                 bigint        not null default 0,
    constraint uq_license_key_hash unique (key_hash),
    constraint ck_license_key_hash check (octet_length(key_hash) = 32),
    constraint ck_license_key_last4 check (key_last4 ~ '^[0-9A-HJKMNP-TV-Z]{4}$'),
    constraint ck_license_buyer_name check (buyer_name = btrim(buyer_name) and char_length(buyer_name) >= 1
        and buyer_name !~ '[[:cntrl:]]'),
    constraint ck_license_edition check (edition in ('RETAIL', 'WHOLESALE', 'BOTH')),
    constraint ck_license_users check (max_users is null or max_users between 1 and 1000000),
    constraint ck_license_branches check (max_branches is null or max_branches between 1 and 1000000),
    constraint ck_license_devices check (max_devices is null or max_devices between 1 and 1000000),
    constraint ck_license_invoices
        check (max_invoices_per_month is null or max_invoices_per_month between 1 and 10000000),
    constraint ck_license_grace check (grace_days between 0 and 365),
    constraint ck_license_dates check (expires_at >= starts_at),
    constraint ck_license_status check (status in ('ISSUED', 'ACTIVE', 'SUSPENDED', 'REVOKED')),
    -- ISSUED has no business; ACTIVE and SUSPENDED always have one (and the time it was bound); REVOKED may be either.
    constraint ck_license_binding check (
        (status = 'ISSUED' and tenant_id is null and activated_at is null)
        or (status in ('ACTIVE', 'SUSPENDED') and tenant_id is not null and activated_at is not null)
        or status = 'REVOKED'),
    constraint ck_license_notes check (notes is null or notes !~ '[[:cntrl:]]')
);

-- One live licence per business; a second key is refused until renewal is built (LIC-10).
create unique index ux_license_tenant_live on license (tenant_id) where status in ('ACTIVE', 'SUSPENDED');
create index ix_license_tenant on license (tenant_id);
create index ix_license_plan on license (plan_id);

alter table license enable row level security;
create policy platform_all on license using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
create policy tenant_read on license for select using (tenant_id = app_current_tenant());

-- Every activation attempt, whatever the outcome (LIC-03): for rate limiting and abuse review. Append-only, like the
-- audit trail. Only the first 8 hex characters of the keyed hash are kept, never the key.
create table license_activation_attempt (
    id               uuid         primary key,
    tenant_id        uuid         not null references tenant (id),
    user_id          uuid,
    at               timestamptz  not null,
    outcome          varchar(30)  not null,
    key_fingerprint  char(8),
    license_id       uuid         references license (id),
    source_ip        varchar(45),
    constraint ck_license_attempt_outcome check (outcome in ('SUCCESS', 'MALFORMED', 'UNKNOWN', 'ALREADY_USED',
        'REVOKED', 'EXPIRED', 'TENANT_ALREADY_LICENSED', 'RATE_LIMITED', 'NOT_CONFIGURED', 'ERROR')),
    constraint ck_license_attempt_fingerprint check (key_fingerprint is null or key_fingerprint ~ '^[0-9a-f]{8}$'),
    constraint ck_license_attempt_license check (license_id is null or outcome = 'SUCCESS')
);
-- The rate limit counts a business's attempts in the last few minutes.
create index ix_license_attempt_tenant_at on license_activation_attempt (tenant_id, at desc);

create or replace function license_activation_attempt_insert_only() returns trigger language plpgsql as $$
begin
    raise exception 'license_activation_attempt is insert-only' using errcode = 'P0001';
end
$$;
create trigger trg_license_attempt_insert_only before update or delete on license_activation_attempt
    for each row execute function license_activation_attempt_insert_only();
create trigger trg_license_attempt_no_truncate before truncate on license_activation_attempt
    for each statement execute function license_activation_attempt_insert_only();

alter table license_activation_attempt enable row level security;
create policy platform_all on license_activation_attempt using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
create policy tenant_read on license_activation_attempt for select using (tenant_id = app_current_tenant());

-- Permissions: only the business owner activates or looks at the licence (rule 13, never by role name).
insert into permission_module (code, label, sort_order)
    select 'subscription', 'Plan and license', coalesce(max(sort_order), 0) + 1 from permission_module;

insert into permission (code, description) values
    ('subscription.license.activate', 'Activate the license key the business bought'),
    ('subscription.license.view', 'See the business''s license: plan, dates and limits');

insert into role_permission (role, permission_code) values
    ('OWNER', 'subscription.license.activate'),
    ('OWNER', 'subscription.license.view');
