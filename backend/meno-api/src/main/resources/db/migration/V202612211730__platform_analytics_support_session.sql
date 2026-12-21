-- platform dashboard (PLT-15, DSH-09, /platform): super-admin analytics and the support session.
--
-- 1. platform_usage(): per business, the invoices it posted today and this calendar month (India date) and its active
--    devices. Numbers only and empty outside the platform realm, like platform_customer_usage(): staff still cannot read
--    a business's own rows (ADR-0020).
-- 2. Support session (PLT-15 "support impersonation with consent"): staff may look at a business only while its owner has
--    an ACTIVE, unexpired support access grant for MENO support (V202612171700). Two security-definer functions are the
--    only door: one tells staff whether such a grant exists, one opens a session and writes the append-only
--    support_access_event row in the same statement (no event, no session). Staff never read the grant table itself.

create function platform_usage()
    returns table (tenant_id uuid, invoices_today bigint, invoices_month bigint, devices bigint)
    language sql
    stable
    security definer
    set search_path = public, pg_temp
as $$
    select t.id,
           (select count(*) from sales_invoice i
             where i.tenant_id = t.id and i.status = 'POSTED'
               and i.doc_date = (now() at time zone 'Asia/Kolkata')::date),
           (select count(*) from sales_invoice i
             where i.tenant_id = t.id and i.status = 'POSTED'
               and i.doc_date >= date_trunc('month', (now() at time zone 'Asia/Kolkata'))::date),
           (select count(*) from device d where d.tenant_id = t.id and d.status = 'ACTIVE')
      from tenant t
     where app_platform()
$$;

create function platform_support_grant(p_tenant uuid)
    returns table (grant_id uuid, scope varchar, granted_at timestamptz, expires_at timestamptz, note varchar)
    language sql
    stable
    security definer
    set search_path = public, pg_temp
as $$
    select g.id, g.scope, g.granted_at, g.expires_at, g.note
      from support_access_grant g
     where app_platform() and g.tenant_id = p_tenant and g.granted_to_kind = 'SUPPORT'
       and g.status = 'ACTIVE' and g.expires_at > now()
$$;

-- Opens a session on the business's active MENO-support grant and records it. Returns no row when there is no grant,
-- so the caller refuses. The staff member's display name is what the business sees; the id is for MENO.
create function platform_support_open(p_tenant uuid, p_staff uuid, p_name text)
    returns table (grant_id uuid, scope varchar, expires_at timestamptz)
    language plpgsql
    volatile
    security definer
    set search_path = public, pg_temp
as $$
declare
    g record;
begin
    if not app_platform() then
        return;
    end if;
    select x.id, x.scope, x.expires_at into g
      from support_access_grant x
     where x.tenant_id = p_tenant and x.granted_to_kind = 'SUPPORT' and x.status = 'ACTIVE' and x.expires_at > now();
    if not found then
        return;
    end if;
    insert into support_access_event (id, tenant_id, grant_id, actor_name, actor_platform_user, action, summary)
    values (gen_random_uuid(), p_tenant, g.id, p_name, p_staff, 'SUPPORT_SESSION_START',
            'Opened a read-only support session');
    grant_id := g.id;
    scope := g.scope;
    expires_at := g.expires_at;
    return next;
end $$;

-- Every call made inside a support session is one event too (the filter in security/ calls this). Same door rules:
-- an active, unexpired grant, or nothing is written and the call is refused. Returns true when the call may go on.
create function support_session_record(p_tenant uuid, p_grant uuid, p_staff uuid, p_name text, p_summary text)
    returns boolean
    language plpgsql
    volatile
    security definer
    set search_path = public, pg_temp
as $$
begin
    if not exists (select 1 from support_access_grant x
                    where x.id = p_grant and x.tenant_id = p_tenant and x.granted_to_kind = 'SUPPORT'
                      and x.status = 'ACTIVE' and x.expires_at > now()) then
        return false;
    end if;
    insert into support_access_event (id, tenant_id, grant_id, actor_name, actor_platform_user, action, summary)
    values (gen_random_uuid(), p_tenant, p_grant, p_name, p_staff, 'SUPPORT_VIEW', left(p_summary, 300));
    return true;
end $$;

insert into platform_permission (code, label, sort_order) values
    ('platform.support.start', 'Open a read-only support session on a business that allowed it', 80);
insert into platform_user_permission (user_id, permission_code)
    select user_id, 'platform.support.start' from platform_user_permission
     where permission_code = 'platform.customer.manage';
