-- audit: tamper-evident chain per tenant (SEC-01, ADR-0016 option 2, audit log only), daily signed anchors, the
-- verifier's last result, and signed-webhook streaming to a customer's SIEM (ADM-18). Export (CSV / JSON) needs no
-- schema. Posted documents and statutory registers get their own chains in their own modules.

-- ---------- chain columns on audit_log ----------
-- seq counts one tenant's entries 1, 2, 3 ... with no gaps; hash = SHA-256 over prev_hash and the entry's fields (see
-- audit_row_hash). Entries written before this migration have no seq and sit outside the chain.
alter table audit_log add column seq bigint, add column prev_hash bytea, add column hash bytea;
create index ix_audit_log_tenant_seq on audit_log (tenant_id, seq);

-- The newest link of each tenant's chain. Updated in the same transaction as the entry, so a rollback leaves no gap.
create table audit_chain_head (
    tenant_id uuid primary key references tenant (id),
    last_seq  bigint not null check (last_seq > 0),
    last_hash bytea  not null
);
alter table audit_chain_head enable row level security;
create policy tenant_isolation on audit_chain_head using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- The one definition of "what is hashed": a JSON array (jsonb prints it in one fixed form), so no field can run into
-- the next and null differs from empty. The writer (trigger) and the verifier both call this function.
create function audit_row_hash(p_prev bytea, p_seq bigint, p_id uuid, p_tenant uuid, p_user uuid, p_action text,
                               p_entity_type text, p_entity_id text, p_summary text, p_before jsonb, p_after jsonb,
                               p_ip text, p_at timestamptz) returns bytea
    language sql stable as $$
    select sha256(convert_to(jsonb_build_array('meno-audit-v1', encode(p_prev, 'hex'), p_seq, p_id, p_tenant, p_user,
        p_action, p_entity_type, p_entity_id, p_summary, p_before, p_after, p_ip,
        floor(extract(epoch from p_at) * 1000000)::bigint)::text, 'UTF8'))
$$;

-- Chains every new entry. One writer per tenant at a time (advisory lock until commit), which is what makes the
-- chain linear; audit writes are short and sit at the end of the business transaction. Values sent by the caller for
-- seq / prev_hash / hash are ignored.
create function audit_log_chain() returns trigger language plpgsql as $$
declare
    head audit_chain_head%rowtype;
begin
    perform pg_advisory_xact_lock(hashtextextended('audit_chain:' || new.tenant_id::text, 0));
    select * into head from audit_chain_head where tenant_id = new.tenant_id for update;
    if found then
        new.seq := head.last_seq + 1;
        new.prev_hash := head.last_hash;
    else
        new.seq := 1;
        new.prev_hash := null;
    end if;
    new.hash := audit_row_hash(new.prev_hash, new.seq, new.id, new.tenant_id, new.user_id, new.action,
        new.entity_type, new.entity_id, new.summary, new.before, new.after, new.ip, new.at);
    insert into audit_chain_head (tenant_id, last_seq, last_hash) values (new.tenant_id, new.seq, new.hash)
    on conflict (tenant_id) do update set last_seq = excluded.last_seq, last_hash = excluded.last_hash;
    return new;
end
$$;
create trigger trg_audit_log_chain before insert on audit_log for each row execute function audit_log_chain();

-- ---------- daily anchors (signed head of the chain) ----------
-- Signed with a server key the database does not hold (HMAC-SHA256, key id kept), so someone who edits both the log
-- and the head still can't forge an anchor. The copy in immutable object storage comes with the Azure set-up.
create table audit_anchor (
    id          uuid primary key,
    tenant_id   uuid        not null references tenant (id),
    anchored_on date        not null,
    last_seq    bigint      not null check (last_seq > 0),
    head_hash   bytea       not null,
    kid         varchar(40) not null,
    signature   bytea       not null,
    created_at  timestamptz not null default now(),
    constraint uq_audit_anchor_day unique (tenant_id, anchored_on)
);
alter table audit_anchor enable row level security;
create policy tenant_isolation on audit_anchor using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
create function audit_anchor_insert_only() returns trigger language plpgsql as $$
begin
    raise exception 'audit_anchor is insert-only' using errcode = 'P0001';
end
$$;
create trigger trg_audit_anchor_insert_only before update or delete on audit_anchor
    for each row execute function audit_anchor_insert_only();

-- ---------- the verifier's latest result (one row per tenant) ----------
create table audit_chain_check (
    tenant_id    uuid primary key references tenant (id),
    checked_at   timestamptz not null,
    ok           boolean     not null,
    rows_checked bigint      not null check (rows_checked >= 0),
    anchors_checked integer  not null check (anchors_checked >= 0),
    broken_seq   bigint,
    reason       varchar(300),
    constraint ck_audit_chain_check_reason check (ok = (reason is null))
);
alter table audit_chain_check enable row level security;
create policy tenant_isolation on audit_chain_check using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- ---------- streaming to a SIEM (ADM-18) ----------
-- The signing secret is not stored: it is derived from a server key, the endpoint and secret_version, shown once
-- when made or rotated. last_seq is the chain position delivered so far; delivery is in order and at least once.
create table audit_stream_endpoint (
    id                uuid primary key,
    tenant_id         uuid         not null references tenant (id),
    label             varchar(80)  not null,
    url               varchar(500) not null,
    enabled           boolean      not null default true,
    key_id            varchar(40)  not null,
    secret_version    integer      not null default 1 check (secret_version > 0),
    last_seq          bigint       not null default 0 check (last_seq >= 0),
    failures          integer      not null default 0 check (failures >= 0),
    next_attempt_at   timestamptz  not null default now(),
    last_status       varchar(200),
    last_delivered_at timestamptz,
    created_at        timestamptz  not null default now(),
    created_by        uuid,
    updated_at        timestamptz  not null default now(),
    updated_by        uuid,
    version           bigint       not null default 0,
    constraint ck_audit_stream_label check (length(btrim(label)) > 0),
    constraint ck_audit_stream_url check (url ~ '^https?://[^\s/?#]+[^\s]*$'),
    constraint uq_audit_stream_tenant_label unique (tenant_id, label)
);
create index ix_audit_stream_endpoint_tenant on audit_stream_endpoint (tenant_id);
create index ix_audit_stream_endpoint_due on audit_stream_endpoint (next_attempt_at) where enabled;
alter table audit_stream_endpoint enable row level security;
create policy tenant_isolation on audit_stream_endpoint using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- ---------- permissions ----------
insert into permission (code, description) values
    ('audit.log.export', 'Download the audit log as CSV or JSON'),
    ('audit.stream.manage', 'Set up and stop streaming the audit log to a security tool');
insert into role_permission (role, permission_code) values
    ('OWNER', 'audit.log.export'),
    ('OWNER', 'audit.stream.manage');
