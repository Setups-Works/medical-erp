-- platform: the super-admin console's customer list and dashboard (PLT-15, DSH-09).
-- Staff see how big each business is (users, branches, set-up progress), never its rows: tenant tables stay closed
-- to the platform realm (ADR-0020), so the counts come from one security-definer function that returns numbers only
-- and answers nothing outside the platform realm.

create or replace function platform_customer_usage()
    returns table (tenant_id uuid, users bigint, branches bigint, steps_done bigint)
    language sql
    stable
    security definer
    set search_path = public, pg_temp
as $$
    select t.id,
           (select count(*) from app_user u where u.tenant_id = t.id and u.status = 'ACTIVE'),
           (select count(*) from branch b where b.tenant_id = t.id),
           (select count(*) from onboarding_progress p
              join onboarding_step s on s.code = p.step
             where p.tenant_id = t.id and p.status = 'DONE' and s.required and s.available)
      from tenant t
     where app_platform()
$$;

insert into platform_permission (code, label, sort_order) values
    ('platform.customer.view', 'See the businesses and the platform dashboard', 60);
insert into platform_user_permission (user_id, permission_code)
    select user_id, 'platform.customer.view' from platform_user_permission
     where permission_code = 'platform.reference.manage';
