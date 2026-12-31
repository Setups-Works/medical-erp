-- tenancy: set-up help (AUT-14, /onboarding/help): the OWNER's side only.
--   * help_call_request      : a request for a set-up call (MENO staff handling it is later work);
--   * support_access_grant   : the owner's time-boxed consent for MENO support (or a partner linked by the sign-up
--                              partner code) to VIEW or ASSIST. It is only a consent record: NOTHING reads or changes
--                              tenant data on the strength of it yet (no platform endpoint, no BYPASSRLS role);
--   * support_access_event   : what support did with a grant, written by FUTURE staff tooling only (append-only).
-- A grant is immutable except for ending it (revoke now, or "expired" once its time has passed); the one-active-grant
-- rule, the final states and "an expired grant is never active" are held here, not only in Java.
--
-- Lists mirrored from Java enums (tenancy.domain.SupportScope / SupportGrantee): scope VIEW | ASSIST and
-- granted_to_kind SUPPORT | PARTNER. Call-time windows are CONFIGURATION (meno.tenancy.help.call-windows), so the
-- column only checks the code's shape. Rules marked "mine" are the builder's; Prakalya / Nitheesh to confirm.

create table help_call_request (
    id              uuid         primary key,
    tenant_id       uuid         not null references tenant (id),
    status          varchar(12)  not null default 'REQUESTED',
    preferred_date  date         not null,
    time_window     varchar(30)  not null,
    phone           varchar(13)  not null,
    language        varchar(30),
    note            varchar(300),
    requested_at    timestamptz  not null,
    requested_by    uuid,
    cancelled_at    timestamptz,
    cancelled_by    uuid,
    created_at      timestamptz  not null,
    created_by      uuid,
    updated_at      timestamptz  not null,
    updated_by      uuid,
    version         bigint       not null default 0,
    constraint ck_help_call_request_status check (status in ('REQUESTED', 'CANCELLED')),
    constraint ck_help_call_request_window check (time_window ~ '^[A-Z][A-Z0-9_]{0,29}$'),
    constraint ck_help_call_request_phone check (phone ~ '^\+91[6-9][0-9]{9}$'),
    constraint ck_help_call_request_language check (language is null or language ~ '^[A-Z][A-Z0-9_]{0,29}$'),
    -- No control characters; a note has no line breaks either (mine).
    constraint ck_help_call_request_note check (note is null or (char_length(note) between 1 and 300
        and note = btrim(note) and note !~ '[[:cntrl:]]')),
    -- A cancelled request says when and by whom; a requested one has neither.
    constraint ck_help_call_request_cancelled check ((status = 'CANCELLED') = (cancelled_at is not null)
        and (status = 'CANCELLED') = (cancelled_by is not null))
);

-- At most one open (REQUESTED) call request per business.
create unique index ux_help_call_request_open on help_call_request (tenant_id) where status = 'REQUESTED';
create index ix_help_call_request_tenant on help_call_request (tenant_id, requested_at desc);

alter table help_call_request enable row level security;
create policy tenant_isolation on help_call_request using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

create table support_access_grant (
    id               uuid         primary key,
    tenant_id        uuid         not null references tenant (id),
    scope            varchar(10)  not null,
    granted_to_kind  varchar(10)  not null,
    -- The sign-up partner code (tenant.partner_code) when granted_to_kind = PARTNER; there is no partner master.
    partner_code     varchar(40),
    -- ACTIVE until revoked or settled as EXPIRED. "Active right now" is ALWAYS status = 'ACTIVE' and expires_at > now()
    -- (the database clock); an ACTIVE row past its time is expired even before anything settles it.
    status           varchar(10)  not null default 'ACTIVE',
    granted_at       timestamptz  not null,
    granted_by       uuid         not null,
    duration_hours   integer      not null,
    expires_at       timestamptz  not null,
    note             varchar(200),
    revoked_at       timestamptz,
    revoked_by       uuid,
    created_at       timestamptz  not null,
    created_by       uuid,
    updated_at       timestamptz  not null,
    updated_by       uuid,
    version          bigint       not null default 0,
    constraint ck_support_grant_scope check (scope in ('VIEW', 'ASSIST')),
    constraint ck_support_grant_kind check (granted_to_kind in ('SUPPORT', 'PARTNER')),
    constraint ck_support_grant_status check (status in ('ACTIVE', 'REVOKED', 'EXPIRED')),
    -- 720 h (30 days) is the hard ceiling; the real maximum is configuration and lower (mine).
    constraint ck_support_grant_duration check (duration_hours > 0 and duration_hours <= 720),
    constraint ck_support_grant_window check (expires_at > granted_at),
    constraint ck_support_grant_partner check ((granted_to_kind = 'PARTNER') = (partner_code is not null)
        and (partner_code is null or partner_code ~ '^[A-Za-z0-9-]{1,40}$')),
    constraint ck_support_grant_note check (note is null or (char_length(note) between 1 and 200
        and note = btrim(note) and note !~ '[[:cntrl:]]')),
    -- Revoked: when and by whom, both or neither; only a REVOKED grant has them.
    constraint ck_support_grant_revoked check ((status = 'REVOKED') = (revoked_at is not null)
        and (status = 'REVOKED') = (revoked_by is not null)),
    constraint ck_support_grant_revoked_after check (revoked_at is null or revoked_at >= granted_at),
    -- Lets support_access_event point at its own tenant's grant only.
    constraint uq_support_grant_tenant unique (id, tenant_id)
);

-- At most one ACTIVE grant per business. An ACTIVE row whose time has passed is settled to EXPIRED by the service
-- before it grants again (the trigger allows that only once expires_at <= now()).
create unique index ux_support_grant_active on support_access_grant (tenant_id) where status = 'ACTIVE';
create index ix_support_grant_tenant on support_access_grant (tenant_id, granted_at desc);

alter table support_access_grant enable row level security;
create policy tenant_isolation on support_access_grant using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- A grant never changes after it is made, and is never deleted. The only changes: ACTIVE -> REVOKED (while it has
-- not expired) and ACTIVE -> EXPIRED (only once its time has passed), each with the housekeeping columns.
create function support_access_grant_guard() returns trigger language plpgsql as $$
begin
    if tg_op = 'DELETE' then
        raise exception 'support access grants are never deleted' using errcode = '23000';
    end if;
    if old.status <> 'ACTIVE' then
        raise exception 'a % support access grant is final', lower(old.status) using errcode = '23000';
    end if;
    if new.id is distinct from old.id or new.tenant_id is distinct from old.tenant_id
            or new.scope is distinct from old.scope or new.granted_to_kind is distinct from old.granted_to_kind
            or new.partner_code is distinct from old.partner_code or new.granted_at is distinct from old.granted_at
            or new.granted_by is distinct from old.granted_by or new.duration_hours is distinct from old.duration_hours
            or new.expires_at is distinct from old.expires_at or new.note is distinct from old.note
            or new.created_at is distinct from old.created_at or new.created_by is distinct from old.created_by then
        raise exception 'a support access grant cannot be changed, only ended' using errcode = '23000';
    end if;
    if new.status = 'REVOKED' then
        if old.expires_at <= now() then
            raise exception 'an expired support access grant cannot be revoked' using errcode = '23000';
        end if;
    elsif new.status = 'EXPIRED' then
        if old.expires_at > now() then
            raise exception 'a support access grant has not expired yet' using errcode = '23000';
        end if;
    else
        raise exception 'a support access grant can only be revoked or expire' using errcode = '23000';
    end if;
    return new;
end $$;

create trigger trg_support_access_grant_guard before update or delete on support_access_grant
    for each row execute function support_access_grant_guard();

-- What support did with a grant. WRITTEN ONLY BY FUTURE MENO STAFF TOOLING (platform side, PLT-28), one row per action;
-- the business only reads it. Append-only: no update, no delete, no truncate. Nothing in the tenant-facing app writes
-- here: the policies below let only the system / bypass context insert, never a signed-in business user.
create table support_access_event (
    id                    uuid          primary key,
    tenant_id             uuid          not null references tenant (id),
    grant_id              uuid          not null,
    occurred_at           timestamptz   not null default now(),
    -- The staff member's display name only (never an email or id the business could not use); the id is for MENO.
    actor_name            varchar(120)  not null,
    actor_platform_user   uuid,
    action                varchar(60)   not null,
    entity_type           varchar(40),
    entity_id             varchar(64),
    summary               varchar(300)  not null,
    created_at            timestamptz   not null default now(),
    constraint fk_support_event_grant foreign key (grant_id, tenant_id)
        references support_access_grant (id, tenant_id),
    constraint ck_support_event_actor check (actor_name = btrim(actor_name) and char_length(actor_name) >= 1
        and actor_name !~ '[[:cntrl:]]'),
    constraint ck_support_event_action check (action ~ '^[A-Z][A-Z0-9_]{1,59}$'),
    constraint ck_support_event_summary check (summary = btrim(summary) and char_length(summary) >= 1
        and summary !~ '[[:cntrl:]]')
);

create index ix_support_event_tenant on support_access_event (tenant_id, occurred_at desc, id desc);
create index ix_support_event_grant on support_access_event (tenant_id, grant_id);

alter table support_access_event enable row level security;
create policy tenant_read on support_access_event for select
    using (tenant_id = app_current_tenant() or app_rls_bypass());
create policy system_write on support_access_event for insert with check (app_rls_bypass());

create function support_access_event_append_only() returns trigger language plpgsql as $$
begin
    raise exception 'support access events are append-only' using errcode = '23000';
end $$;

create trigger trg_support_access_event_rows before update or delete on support_access_event
    for each row execute function support_access_event_append_only();
create trigger trg_support_access_event_truncate before truncate on support_access_event
    for each statement execute function support_access_event_append_only();

-- Permissions (ADR-0014). The page is the owner's (PAGES.md "OW"): only the OWNER can see the consent and grant or
-- stop it, like the other owner-only onboarding permissions.
insert into permission (code, description) values
    ('tenancy.help.view', 'See set-up help: call request, support access and what support did'),
    ('tenancy.help.manage', 'Request a set-up call and give or stop support access');

insert into role_permission (role, permission_code) values
    ('OWNER', 'tenancy.help.view'),
    ('OWNER', 'tenancy.help.manage');
