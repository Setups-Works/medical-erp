-- platform: the onboarding pipeline (PLT-28, /platform/onboarding, Hub #1352 / #1353). Where every business stands between
-- sign-up and its first bills, who at MENO helps it, and the messages sent to owners who got stuck.
--
-- Staff still read no tenant rows (ADR-0020). Two security-definer functions are the only door, both empty outside the
-- platform realm: platform_onboarding_pipeline() returns codes, dates and counts; platform_onboarding_contact() returns the
-- owner's address for one business, used by the server to send a message and shown to staff masked only.

-- The words for a step, for staff and for messages (the web app has its own, longer copy for owners).
alter table onboarding_step add column label varchar(60);
update onboarding_step set label = case code
    when 'BUSINESS' then 'Business profile'
    when 'COMPANY' then 'Company & GST'
    when 'LICENCES' then 'Licences & pharmacist'
    when 'BRANCHES' then 'Branches'
    when 'BOOKS' then 'Books'
    when 'CONFIGURATION' then 'Billing preferences'
    when 'TEAM' then 'Team'
    when 'DATA' then 'Data import'
    when 'DEVICES' then 'Devices & printers'
    when 'PLAN' then 'Plan'
    when 'PRACTICE' then 'Practice'
    else code end;
alter table onboarding_step alter column label set not null;
alter table onboarding_step add constraint ck_onboarding_step_label check (length(btrim(label)) > 0);

-- Stage = the first thing still to do: VERIFY (nothing confirmed yet, or every step done but an owner's email is not
-- confirmed, which blocks go-live as in OwnerEmailVerifiedCheck), a required step's code, GO_LIVE, LIVE (fewer than p_bills bills) or FIRST_BILLS.
-- stage_since = the last time the business moved forward. Bills count from posting, so a bill cancelled later still counts;
-- counting stops at p_bills. Practice copies (PLT-38) are not customers and are left out.
create function platform_onboarding_pipeline(p_bills integer)
    returns table (tenant_id uuid, stage varchar, stage_since timestamptz, verified boolean, live boolean, bills bigint,
                   steps_done bigint, last_activity_at timestamptz)
    language sql
    stable
    security definer
    set search_path = public, pg_temp
as $$
    select t.id,
           (case when t.go_live_at is not null and b.bills >= p_bills then 'FIRST_BILLS'
                 when t.go_live_at is not null then 'LIVE'
                 when o.email_verified_at is null and o.mobile_verified_at is null and p.done = 0 then 'VERIFY'
                 when n.code is not null then n.code
                 when not o.emails_ok then 'VERIFY'
                 else 'GO_LIVE' end)::varchar,
           greatest(t.created_at, o.email_verified_at, o.mobile_verified_at, p.last_at, t.go_live_at),
           (o.email_verified_at is not null or o.mobile_verified_at is not null or t.go_live_at is not null),
           t.go_live_at is not null,
           b.bills,
           p.done,
           greatest(t.created_at, p.last_at, t.go_live_at, a.last_login_at)
      from tenant t
      cross join lateral (select max(u.email_verified_at) as email_verified_at, max(u.mobile_verified_at) as mobile_verified_at,
                                 coalesce(bool_and(u.email_verified_at is not null), false) as emails_ok
                            from app_user u join user_role ur on ur.user_id = u.id and ur.role = 'OWNER'
                           where u.tenant_id = t.id) o
      cross join lateral (select max(u.last_login_at) as last_login_at from app_user u where u.tenant_id = t.id) a
      cross join lateral (select count(*) filter (where s.required and s.available) as done, max(g.updated_at) as last_at
                            from onboarding_progress g join onboarding_step s on s.code = g.step
                           where g.tenant_id = t.id and g.status = 'DONE') p
      left join lateral (select s.code from onboarding_step s
                          where s.required and s.available
                            and not exists (select 1 from onboarding_progress g
                                             where g.tenant_id = t.id and g.step = s.code and g.status = 'DONE')
                          order by s.sort_order limit 1) n on true
      cross join lateral (select count(*) as bills
                            from (select 1 from sales_invoice i
                                   where i.tenant_id = t.id and i.posted_at is not null limit p_bills) x) b
     where app_platform()
       and not exists (select 1 from tenant_sandbox x where x.tenant_id = t.id)
$$;

create function platform_onboarding_contact(p_tenant uuid)
    returns table (email varchar, mobile varchar)
    language sql
    stable
    security definer
    set search_path = public, pg_temp
as $$
    select u.email, u.mobile from app_user u join user_role ur on ur.user_id = u.id and ur.role = 'OWNER'
     where app_platform() and u.tenant_id = p_tenant and u.status = 'ACTIVE'
     order by u.created_at, u.id limit 1
$$;

-- Who at MENO helps a business through set-up. No row = nobody yet.
create table onboarding_case (
    tenant_id   uuid         primary key references tenant (id),
    helper_id   uuid         references platform_user (id),
    created_at  timestamptz  not null,
    created_by  uuid         not null references platform_user (id),
    updated_at  timestamptz  not null,
    updated_by  uuid         not null references platform_user (id),
    version     bigint       not null default 1,
    constraint ck_onboarding_case_version check (version >= 1)
);
create index ix_onboarding_case_helper on onboarding_case (helper_id) where helper_id is not null;
alter table onboarding_case enable row level security;
create policy platform_only on onboarding_case using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());

-- Message templates (data, so wording changes without a release). {business}, {step} and {link} are filled in when sent.
-- whatsapp_template is the name approved by WhatsApp; its three placeholders are the same values in that order.
create table onboarding_nudge_template (
    code               varchar(30)    primary key,
    audience           varchar(10)    not null,
    label              varchar(80)    not null,
    subject            varchar(150)   not null,
    body               varchar(2000)  not null,
    whatsapp_template  varchar(100),
    sort_order         integer        not null unique,
    active             boolean        not null default true,
    constraint ck_onboarding_nudge_template_code check (code ~ '^[A-Z][A-Z_]{1,29}$'),
    constraint ck_onboarding_nudge_template_audience check (audience in ('VERIFY', 'SETUP', 'GO_LIVE', 'LIVE')),
    constraint ck_onboarding_nudge_template_text check (length(btrim(label)) > 0 and length(btrim(subject)) > 0
        and length(btrim(body)) > 0 and subject !~ '[[:cntrl:]]')
);
alter table onboarding_nudge_template enable row level security;
create policy platform_only on onboarding_nudge_template using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());

insert into onboarding_nudge_template (code, audience, label, subject, body, whatsapp_template, sort_order) values
    ('VERIFY_REMINDER', 'VERIFY', 'Confirm your email', 'Confirm your email to go live on MENO',
     E'Hello,\n\n{business} signed up for MENO, but the email address is not confirmed yet. It has to be confirmed before you can go live.\n\nSign in and confirm it here:\n{link}\n\nNeed a hand? Book a set-up call from Set-up help in MENO.\n\nThe MENO team', 'meno_setup_verify', 10),
    ('SETUP_REMINDER', 'SETUP', 'Continue your set-up', 'Continue setting up {business} on MENO',
     E'Hello,\n\nThe set-up of {business} is waiting at "{step}". Everything you entered is saved, so you can carry on from there:\n{link}\n\nNeed a hand? Book a set-up call from Set-up help in MENO.\n\nThe MENO team', 'meno_setup_continue', 20),
    ('SETUP_OFFER_HELP', 'SETUP', 'Offer a set-up call', 'Can we help you set up {business}?',
     E'Hello,\n\nWe noticed the set-up of {business} stopped at "{step}". If something is unclear, we can go through it with you on a call. Book one from Set-up help in MENO, or carry on here:\n{link}\n\nThe MENO team', 'meno_setup_help', 30),
    ('GO_LIVE_REMINDER', 'GO_LIVE', 'Ready to go live', '{business} is almost ready to go live on MENO',
     E'Hello,\n\nThe set-up steps of {business} are done. Check the last points and choose your go-live date here:\n{link}\n\nThe MENO team', 'meno_setup_go_live', 40),
    ('FIRST_BILLS_HELP', 'LIVE', 'Help with the first bills', 'How is billing going at {business}?',
     E'Hello,\n\n{business} is live on MENO. If your team needs help with the first bills, open a support ticket from Help in MENO and we will answer.\n\n{link}\n\nThe MENO team', 'meno_first_bills', 50);

-- One row per message, never changed. The id comes from the browser, so a repeated click or retry sends nothing twice.
create table onboarding_nudge (
    id             uuid         primary key,
    tenant_id      uuid         not null references tenant (id),
    template_code  varchar(30)  not null references onboarding_nudge_template (code),
    channel        varchar(10)  not null,
    stage          varchar(30)  not null,
    sent_to        varchar(254) not null,
    sent_by        uuid         not null references platform_user (id),
    sent_at        timestamptz  not null,
    constraint ck_onboarding_nudge_channel check (channel in ('EMAIL', 'WHATSAPP')),
    -- Masked, so the history holds no address.
    constraint ck_onboarding_nudge_masked check (position('*' in sent_to) > 0)
);
create index ix_onboarding_nudge_tenant on onboarding_nudge (tenant_id, sent_at desc);
alter table onboarding_nudge enable row level security;
create policy platform_read on onboarding_nudge for select using (app_platform() or app_rls_bypass());
create policy platform_insert on onboarding_nudge for insert with check (app_platform() or app_rls_bypass());

insert into platform_permission (code, label, sort_order) values
    ('platform.onboarding.manage', 'Assign helpers and send set-up reminders to owners', 85);
insert into platform_user_permission (user_id, permission_code)
    select user_id, 'platform.onboarding.manage' from platform_user_permission
     where permission_code = 'platform.customer.manage';
