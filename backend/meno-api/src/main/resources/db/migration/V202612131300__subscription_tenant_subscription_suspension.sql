-- subscription + platform: the plan a business is on (PLT-14) and suspend / resume of a business (PLT-15).
-- A subscription snapshots its plan's edition, limits and features, so later plan edits never change a sale already made.
-- The staff realm reads and writes subscriptions (platform data); a business can read only its own row.
-- Suspension: the staff realm never updates tenant rows directly (ADR-0020); one security-definer function flips the
-- status and writes the reason, and answers nothing outside the platform realm.

create table tenant_subscription (
    id                      uuid          primary key,
    tenant_id               uuid          not null references tenant (id),
    plan_id                 uuid          not null references plan (id),
    plan_code               varchar(40)   not null,
    plan_name               varchar(100)  not null,
    edition                 varchar(10)   not null,
    max_users               integer,
    max_branches            integer,
    max_devices             integer,
    max_invoices_per_month  integer,
    features                text[]        not null default '{}',
    grace_days              integer       not null,
    is_trial                boolean       not null default false,
    starts_on               date          not null,
    ends_on                 date          not null,
    created_at              timestamptz   not null,
    created_by              uuid,
    updated_at              timestamptz   not null,
    updated_by              uuid,
    version                 bigint        not null default 0,
    constraint uq_tenant_subscription_tenant unique (tenant_id),
    constraint ck_tenant_subscription_edition check (edition in ('RETAIL', 'WHOLESALE', 'BOTH')),
    constraint ck_tenant_subscription_users check (max_users is null or max_users between 1 and 1000000),
    constraint ck_tenant_subscription_branches check (max_branches is null or max_branches between 1 and 1000000),
    constraint ck_tenant_subscription_devices check (max_devices is null or max_devices between 1 and 1000000),
    constraint ck_tenant_subscription_invoices
        check (max_invoices_per_month is null or max_invoices_per_month between 1 and 10000000),
    constraint ck_tenant_subscription_grace check (grace_days between 0 and 365),
    constraint ck_tenant_subscription_dates check (ends_on >= starts_on)
);

alter table tenant_subscription enable row level security;
create policy platform_all on tenant_subscription using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
create policy tenant_read on tenant_subscription for select using (tenant_id = app_current_tenant());

alter table tenant add column suspended_at timestamptz;
alter table tenant add column suspension_reason varchar(300);
alter table tenant add constraint ck_tenant_suspension_reason
    check (suspension_reason is null or (suspension_reason = btrim(suspension_reason)
        and char_length(suspension_reason) between 3 and 300 and suspension_reason !~ '[[:cntrl:]]'));

create or replace function platform_set_tenant_status(p_tenant uuid, p_status text, p_reason text, p_by uuid)
    returns boolean
    language plpgsql
    security definer
    set search_path = public, pg_temp
as $$
begin
    if not app_platform() then
        return false;
    end if;
    if p_status = 'SUSPENDED' then
        update tenant set status = 'SUSPENDED', suspended_at = now(), suspension_reason = p_reason,
                          updated_at = now(), updated_by = p_by, version = version + 1
         where id = p_tenant and status = 'ACTIVE';
    elsif p_status = 'ACTIVE' then
        update tenant set status = 'ACTIVE', suspended_at = null, suspension_reason = null,
                          updated_at = now(), updated_by = p_by, version = version + 1
         where id = p_tenant and status = 'SUSPENDED';
    else
        return false;
    end if;
    return found;
end
$$;

insert into platform_permission (code, label, sort_order) values
    ('platform.customer.manage', 'Give a business a plan, suspend and resume it', 70);
insert into platform_user_permission (user_id, permission_code)
    select user_id, 'platform.customer.manage' from platform_user_permission
     where permission_code = 'platform.reference.manage';
