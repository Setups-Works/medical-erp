-- subscription management (PLT-14, /admin/subscription): the usage the business sees against its plan now also counts its
-- active devices and the invoices it posted this calendar month (India date, the business day). Numbers only, for the
-- current business, like before. The return type changes, so the function is replaced.
drop function if exists subscription_usage();

create function subscription_usage()
    returns table (users bigint, branches bigint, devices bigint, invoices_this_month bigint)
    language sql
    stable
    security definer
    set search_path = public, pg_temp
as $$
    select (select count(*) from app_user u where u.tenant_id = app_current_tenant() and u.status = 'ACTIVE'),
           (select count(*) from branch b where b.tenant_id = app_current_tenant()),
           (select count(*) from device d where d.tenant_id = app_current_tenant() and d.status = 'ACTIVE'),
           (select count(*) from sales_invoice i
             where i.tenant_id = app_current_tenant() and i.status = 'POSTED'
               and i.doc_date >= date_trunc('month', (now() at time zone 'Asia/Kolkata'))::date)
     where app_current_tenant() is not null
$$;
