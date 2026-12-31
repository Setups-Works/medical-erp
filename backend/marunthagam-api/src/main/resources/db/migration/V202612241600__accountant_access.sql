-- identity: Accountant (CA) access (/admin/accountant-access, PLT-27). An outside accountant is invited by email as the read-only role EXTERNAL_ACCOUNTANT (books, GST and reports: every
-- view and export permission of those areas, nothing that writes), for a chosen number of days. The invitation is the ordinary one (invitation); accountant_access adds the time box and
-- the revoke, and accountant_view is the append-only record of every call the accountant makes (the security filter calls accountant_access_record() on each request).
insert into role (code, label, invitable, sort_order) values
    ('EXTERNAL_ACCOUNTANT', 'External accountant', false, (select coalesce(max(sort_order), 0) + 1 from role));

insert into role_permission (role, permission_code)
select 'EXTERNAL_ACCOUNTANT', code from permission
 where code ~ '\.(view|export)$'
   and ((code ~ '^(accounting|finance|gst)\.') or (code ~ '^reporting\.' and code !~ '^reporting\.export\.'));

insert into permission (code, description) values
    ('identity.accountant.view', 'See the outside accountants, their access and what they viewed'),
    ('identity.accountant.manage', 'Invite, extend and end an outside accountant''s access');
insert into role_permission (role, permission_code) values
    ('OWNER', 'identity.accountant.view'), ('OWNER', 'identity.accountant.manage');

create table accountant_access (
    id             uuid         primary key,
    tenant_id      uuid         not null references tenant (id),
    invitation_id  uuid         not null unique references invitation (id),
    -- The first moment the accountant can no longer see anything (the end of the chosen last day, India time).
    access_ends_at timestamptz  not null,
    note           varchar(200),
    revoked_at     timestamptz,
    revoked_by     uuid,
    created_at     timestamptz  not null,
    created_by     uuid,
    updated_at     timestamptz  not null,
    updated_by     uuid,
    version        bigint       not null default 0,
    constraint ck_accountant_access_note check (note is null or length(btrim(note)) between 1 and 200),
    constraint ck_accountant_access_ends check (access_ends_at > created_at),
    constraint ck_accountant_access_revoked check (revoked_by is null or revoked_at is not null)
);
create index ix_accountant_access_tenant on accountant_access (tenant_id, created_at desc, id);
alter table accountant_access enable row level security;
create policy tenant_isolation on accountant_access using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

create table accountant_view (
    id         uuid         primary key default gen_random_uuid(),
    tenant_id  uuid         not null references tenant (id),
    access_id  uuid         not null references accountant_access (id),
    user_id    uuid         not null,
    at         timestamptz  not null default now(),
    method     varchar(8)   not null,
    -- The path only, never the query string: it can carry a customer's name or phone.
    path       varchar(300) not null
);
create index ix_accountant_view_access on accountant_view (tenant_id, access_id, at desc);
alter table accountant_view enable row level security;
create policy tenant_isolation on accountant_view using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

create function accountant_view_append_only() returns trigger language plpgsql as $$
begin
    raise exception 'accountant_view is append-only';
end $$;
create trigger trg_accountant_view_no_change before update or delete on accountant_view
    for each row execute function accountant_view_append_only();

-- The door for an external accountant: on EVERY call the filter asks whether this person's access is still open (database clock) and, in the same statement, writes the view.
-- Returns OK (recorded), ENDED (revoked, past its last day, or the person has no access row) .
create function accountant_access_record(p_tenant uuid, p_user uuid, p_method text, p_path text)
    returns text
    language plpgsql
    volatile
    security definer
    set search_path = public, pg_temp
as $$
declare
    a record;
begin
    select x.id, x.revoked_at, x.access_ends_at into a
      from accountant_access x join invitation i on i.id = x.invitation_id
     where x.tenant_id = p_tenant and i.accepted_user_id = p_user;
    if not found or a.revoked_at is not null or a.access_ends_at <= now() then
        return 'ENDED';
    end if;
    insert into accountant_view (tenant_id, access_id, user_id, method, path)
    values (p_tenant, a.id, p_user, left(p_method, 8), left(p_path, 300));
    return 'OK';
end $$;
