-- audit: keep monthly partitions of audit_log created ahead of time (audit/AGENTS.md open point).
--
-- V202611291200 created months up to 2027-12; rows after that would land in audit_log_default, and once the default
-- partition holds rows for a month, that month can no longer be added. The app (AuditPartitionJob) calls this
-- function at start-up and daily. The app's database role has no DDL rights, so the function runs as its owner
-- (the Flyway role) and can do exactly one thing: create the missing monthly partitions from this month up to
-- p_ahead months ahead.
--
-- Bounds: audit_log_add_month() turns a date into timestamptz bounds in the session time zone, so partitions created
-- by different clients could disagree and overlap. Each new month therefore starts where the previous month's
-- partition ends (read from the catalogue) and runs one calendar month on; only when there is no previous partition
-- does it fall back to UTC midnight.

create or replace function audit_log_ensure_months(p_ahead integer)
    returns table (month date, created boolean, blocked boolean)
    language plpgsql
    security definer
    set search_path = public, pg_temp
    set timezone = 'UTC'
as $$
declare
    first_month date := date_trunc('month', now())::date;
    m           date;
    part        text;
    prev_bound  text;
    lower_at    timestamptz;
    upper_at    timestamptz;
begin
    if p_ahead is null or p_ahead < 0 or p_ahead > 36 then
        raise exception 'audit_log_ensure_months: months ahead must be between 0 and 36' using errcode = '22023';
    end if;

    -- Several API instances may run this at the same moment; one at a time, released at commit.
    perform pg_advisory_xact_lock(hashtext('audit_log_ensure_months'));

    for m in select generate_series(first_month, (first_month + make_interval(months => p_ahead))::date,
                                    interval '1 month')::date loop
        part := 'audit_log_' || to_char(m, 'YYYY_MM');
        continue when to_regclass(part) is not null;

        select pg_get_expr(c.relpartbound, c.oid) into prev_bound
          from pg_class c
         where c.oid = to_regclass('audit_log_' || to_char((m - interval '1 month')::date, 'YYYY_MM'));

        if prev_bound is not null then
            -- "FOR VALUES FROM ('…') TO ('…')": the TO literal carries its offset, so the cast is exact.
            lower_at := substring(prev_bound from 'TO \(''([^'']+)''\)')::timestamptz;
        else
            lower_at := m::timestamp at time zone 'UTC';
        end if;
        upper_at := lower_at + interval '1 month';

        if exists (select 1 from audit_log_default where at >= lower_at and at < upper_at) then
            -- Can't attach over rows already in the default partition; the job reports it so someone moves them.
            month := m; created := false; blocked := true;
            return next;
            continue;
        end if;

        execute format('create table %I partition of audit_log for values from (%L) to (%L)',
                       part, lower_at, upper_at);
        month := m; created := true; blocked := false;
        return next;
    end loop;
end
$$;

comment on function audit_log_ensure_months(integer) is
    'Creates the missing monthly audit_log partitions from this month to p_ahead (0..36) months ahead; '
    'returns one row per month it created or could not create (blocked by rows in audit_log_default).';
