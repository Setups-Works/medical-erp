-- Retire the synthetic seed tenants (Hub #139). A seed tenant is one that has a user whose email ends in @seed.example
-- (scripts/dev/seed-staging.mjs creates them). It deletes the tenant's business data and suspends the tenant.
-- It deliberately keeps the tenant row, its users and ALL audit tables: the audit log is insert-only and hash-chained
-- (audit rule 1), so a reset must never delete it. Real tenants are never touched.
-- Run through infrastructure/scripts/reset-staging.sh; it works as a normal table owner (no superuser needed).
set app.rls_bypass = 'on';

do $$
declare
    ids uuid[];
    t text;
    pending text[];
    still text[];
    n bigint;
    pass int := 0;
begin
    select coalesce(array_agg(distinct tenant_id), '{}') into ids from app_user where email like '%@seed.example';
    raise notice 'seed tenants: %', cardinality(ids);
    if cardinality(ids) = 0 then
        return;
    end if;

    -- Every ordinary table with a tenant_id, except the tenant's identity and the audit tables.
    select coalesce(array_agg(c.table_name order by c.table_name), '{}') into pending
    from information_schema.columns c
    join information_schema.tables tb on tb.table_schema = c.table_schema and tb.table_name = c.table_name
    where c.table_schema = 'public' and c.column_name = 'tenant_id' and tb.table_type = 'BASE TABLE'
      and c.table_name not in ('app_user', 'tenant') and c.table_name not like 'audit\_%'
      and not exists (select 1 from pg_inherits i join pg_class k on k.oid = i.inhrelid
                      where k.relname = c.table_name and k.relnamespace = 'public'::regnamespace);

    -- Delete in passes: a table whose rows are still referenced raises a foreign-key error and waits for the next pass.
    while cardinality(pending) > 0 and pass < 60 loop
        pass := pass + 1;
        still := '{}';
        foreach t in array pending loop
            begin
                execute format('delete from %I where tenant_id = any($1)', t) using ids;
                get diagnostics n = row_count;
                if n > 0 then raise notice 'deleted % rows from %', n, t; end if;
            exception when foreign_key_violation then
                still := still || t;
            end;
        end loop;
        exit when still = pending;
        pending := still;
    end loop;
    if cardinality(pending) > 0 then
        raise exception 'could not empty tables (foreign keys): %', pending;
    end if;

    update tenant set status = 'SUSPENDED' where id = any(ids) and status <> 'SUSPENDED';
    raise notice 'seed tenants suspended';
end
$$;
