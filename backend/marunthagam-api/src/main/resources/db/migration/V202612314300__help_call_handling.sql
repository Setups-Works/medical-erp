-- Marunthagam staff handle set-up call requests (AUT-14, PLT-28): give one a helper and a time, then finish it with a note.
-- The business sees the helper's name and the time; the note stays with staff.
alter table help_call_request add column helper_id uuid references platform_user (id);
alter table help_call_request add column helper_name varchar(200);
alter table help_call_request add column scheduled_at timestamptz;
alter table help_call_request add column closed_at timestamptz;
alter table help_call_request add column closed_by uuid references platform_user (id);
alter table help_call_request add column outcome varchar(300);
alter table help_call_request drop constraint ck_help_call_request_status;
alter table help_call_request add constraint ck_help_call_request_status check (status in ('REQUESTED', 'SCHEDULED', 'DONE', 'CANCELLED'));
alter table help_call_request add constraint ck_help_call_request_scheduled check (
    (helper_id is null) = (scheduled_at is null) and (helper_id is null) = (helper_name is null)
    and (status <> 'SCHEDULED' or scheduled_at is not null) and (status <> 'REQUESTED' or scheduled_at is null));
alter table help_call_request add constraint ck_help_call_request_closed check (
    (status = 'DONE') = (closed_at is not null) and (closed_at is null) = (closed_by is null) and (closed_at is null) = (outcome is null));
alter table help_call_request add constraint ck_help_call_request_outcome check (outcome is null or (btrim(outcome) <> '' and outcome !~ '[[:cntrl:]]'));
-- Still at most one open request per business, and a scheduled one is open.
drop index ux_help_call_request_open;
create unique index ux_help_call_request_open on help_call_request (tenant_id) where status in ('REQUESTED', 'SCHEDULED');

create function platform_help_calls()
    returns table (id uuid, tenant_id uuid, business varchar, code varchar, status varchar, preferred_date date, time_window varchar,
                   phone varchar, language varchar, note varchar, requested_at timestamptz, helper_id uuid, helper_name varchar,
                   scheduled_at timestamptz, closed_at timestamptz, outcome varchar, version bigint)
    language sql
    stable
    security definer
    set search_path = public, pg_temp
as $$
    select c.id, c.tenant_id, t.name, t.code, c.status, c.preferred_date, c.time_window, c.phone, c.language, c.note, c.requested_at,
           c.helper_id, c.helper_name, c.scheduled_at, c.closed_at, c.outcome, c.version
      from help_call_request c join tenant t on t.id = c.tenant_id
     where app_platform() and c.status <> 'CANCELLED'
$$;

-- Both answer true only when the request was still open at this version.
create function platform_help_call_schedule(p_id uuid, p_version bigint, p_helper uuid, p_at timestamptz)
    returns boolean
    language plpgsql
    volatile
    security definer
    set search_path = public, pg_temp
as $$
begin
    if not app_platform() then
        return false;
    end if;
    update help_call_request c set status = 'SCHEDULED', helper_id = u.id, helper_name = left(u.full_name, 200), scheduled_at = p_at,
           updated_at = now(), version = c.version + 1
      from platform_user u
     where c.id = p_id and c.version = p_version and c.status in ('REQUESTED', 'SCHEDULED') and u.id = p_helper and u.active;
    return found;
end $$;

create function platform_help_call_close(p_id uuid, p_version bigint, p_staff uuid, p_outcome text)
    returns boolean
    language plpgsql
    volatile
    security definer
    set search_path = public, pg_temp
as $$
begin
    if not app_platform() then
        return false;
    end if;
    update help_call_request set status = 'DONE', closed_at = now(), closed_by = p_staff, outcome = p_outcome, updated_at = now(),
           version = version + 1
     where id = p_id and version = p_version and status in ('REQUESTED', 'SCHEDULED');
    return found;
end $$;
