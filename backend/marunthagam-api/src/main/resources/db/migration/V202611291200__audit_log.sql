-- audit: append-only audit trail (PLT-12, root AGENTS.md rule 10) and the permission for the Audit report
-- (/reports/audit).

-- ---------- audit_log (tenant data, RLS, partitioned by month) ----------
-- One row per write or sign-in: who, when, what, and the before / after values with secrets and personal details
-- masked by the app. Partitioned by month on `at` so old months can be detached and archived without a big delete.
-- The primary key includes `at` because PostgreSQL requires the partition key in every unique constraint.
create table audit_log (
    id           uuid         not null,
    tenant_id    uuid         not null references tenant (id),
    user_id      uuid,
    action       varchar(40)  not null,
    entity_type  varchar(40)  not null,
    entity_id    varchar(100),
    summary      varchar(300) not null,
    before       jsonb,
    after        jsonb,
    ip           varchar(45),
    at           timestamptz  not null,
    primary key (id, at),
    constraint ck_audit_log_action check (action ~ '^[A-Z][A-Z_]{1,39}$'),
    constraint ck_audit_log_entity_type check (entity_type ~ '^[A-Z][A-Z_]{1,39}$'),
    constraint ck_audit_log_summary check (length(btrim(summary)) > 0),
    constraint ck_audit_log_before check (before is null or jsonb_typeof(before) = 'object'),
    constraint ck_audit_log_after check (after is null or jsonb_typeof(after) = 'object')
) partition by range (at);

-- Newest first per tenant, and the report's filters (person, record).
create index ix_audit_log_tenant_at on audit_log (tenant_id, at desc, id desc);
create index ix_audit_log_tenant_user on audit_log (tenant_id, user_id, at desc);
create index ix_audit_log_tenant_entity on audit_log (tenant_id, entity_type, entity_id, at desc);

-- Monthly partitions. Rows outside every month land in the default partition, so a missing month never loses an
-- entry; a later job adds months ahead (see audit/AGENTS.md).
create or replace function audit_log_add_month(p_month date) returns void language plpgsql as $$
declare
    from_date date := date_trunc('month', p_month)::date;
    name      text := 'audit_log_' || to_char(from_date, 'YYYY_MM');
begin
    execute format('create table if not exists %I partition of audit_log for values from (%L) to (%L)',
                   name, from_date, (from_date + interval '1 month')::date);
end
$$;

do $$
declare
    m date;
begin
    for m in select generate_series(date '2026-11-01', date '2027-12-01', interval '1 month')::date loop
        perform audit_log_add_month(m);
    end loop;
end
$$;
create table audit_log_default partition of audit_log default;

-- Insert-only (audit rule 1): even the app's own database role can't change or remove an entry.
create or replace function audit_log_insert_only() returns trigger language plpgsql as $$
begin
    raise exception 'audit_log is insert-only' using errcode = 'P0001';
end
$$;
create trigger trg_audit_log_insert_only before update or delete on audit_log
    for each row execute function audit_log_insert_only();

alter table audit_log enable row level security;
create policy tenant_isolation on audit_log using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- ---------- permission (seed, VALIDATION_AND_BUSINESS_RULES.md §3) ----------
-- PAGES.md: /reports/audit is for OW and AU. The Auditor role isn't seeded yet; it gets audit.log.view when it is.
insert into permission_module (code, label, sort_order) values ('audit', 'Audit', 4);

insert into permission (code, description) values
    ('audit.log.view', 'See the audit report: who changed what, and when');

insert into role_permission (role, permission_code) values
    ('OWNER', 'audit.log.view');
