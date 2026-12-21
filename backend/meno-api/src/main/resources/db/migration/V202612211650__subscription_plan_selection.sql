-- subscription: the business picks its own plan on a trial (PLT-14, /onboarding/plan).
-- * subscription_usage(): numbers-only counts for the CURRENT business (the business's own users and branches), like
--   platform_customer_usage() is for staff. It lets the plan page show "3 of 5 users" and refuse a plan the business
--   has already outgrown, without the subscription module reading identity's or tenancy's tables.
-- * The set-up step PLAN becomes available (it was listed since the first onboarding migration, unavailable).
-- * Permissions: only the owner sees and chooses the plan (rule 13, never by role name).

create or replace function subscription_usage()
    returns table (users bigint, branches bigint)
    language sql
    stable
    security definer
    set search_path = public, pg_temp
as $$
    select (select count(*) from app_user u where u.tenant_id = app_current_tenant() and u.status = 'ACTIVE'),
           (select count(*) from branch b where b.tenant_id = app_current_tenant())
     where app_current_tenant() is not null
$$;

update onboarding_step set available = true where code = 'PLAN';

insert into permission (code, description) values
    ('subscription.plan.view', 'See the plan, its limits and the plans on offer'),
    ('subscription.plan.manage', 'Choose the business''s plan (start a trial)');

insert into role_permission (role, permission_code) values
    ('OWNER', 'subscription.plan.view'),
    ('OWNER', 'subscription.plan.manage');
