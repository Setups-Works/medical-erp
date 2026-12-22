-- subscription: the license console (LIC-02, LIC-08). Staff issue keys and manage licenses. New: the replay key of an
-- issue request, the insert-only history, field rules for the buyer, the staff permissions and the privileged actions.
alter table license add column idempotency_key uuid;
alter table license add constraint uq_license_idempotency unique (idempotency_key);
alter table license add constraint ck_license_buyer_gstin
    check (buyer_gstin is null or buyer_gstin ~ '^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$');
alter table license add constraint ck_license_buyer_email
    check (buyer_email is null or buyer_email ~ '^[^@[:space:]]+@[^@[:space:]]+\.[^@[:space:]]+$');
alter table license add constraint ck_license_buyer_phone check (buyer_phone is null or buyer_phone ~ '^[6-9][0-9]{9}$');
create index ix_license_status_expiry on license (status, expires_at);

create table license_event (
    id         uuid         primary key,
    license_id uuid         not null references license (id),
    type       varchar(20)  not null,
    summary    varchar(300) not null,
    reason     varchar(300),
    by_staff   uuid,
    at         timestamptz  not null,
    constraint ck_license_event_type check (type in ('ISSUED', 'ACTIVATED', 'EXTENDED', 'PLAN_CHANGED', 'SUSPENDED',
        'RESUMED', 'REVOKED', 'KEY_REISSUED', 'TRANSFERRED')),
    constraint ck_license_event_reason check (type in ('ISSUED', 'ACTIVATED') or reason is not null)
);
create index ix_license_event_license on license_event (license_id, at desc);
create or replace function license_event_insert_only() returns trigger language plpgsql as $$
begin
    raise exception 'license_event is insert-only' using errcode = 'P0001';
end
$$;
create trigger trg_license_event_insert_only before update or delete on license_event
    for each row execute function license_event_insert_only();
create trigger trg_license_event_no_truncate before truncate on license_event
    for each statement execute function license_event_insert_only();
alter table license_event enable row level security;
create policy platform_all on license_event using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());

insert into platform_permission (code, label, sort_order) values
    ('platform.license.view',   'See license keys sold, their history and activations', 800),
    ('platform.license.manage', 'Issue license keys and extend, suspend, revoke or transfer licenses', 810);
-- Staff who already give businesses their plans sell and manage licenses.
insert into platform_user_permission (user_id, permission_code)
    select user_id, p.code from platform_user_permission
    cross join (values ('platform.license.view'), ('platform.license.manage')) as p (code)
    where permission_code = 'platform.customer.manage'
    on conflict do nothing;

-- SEC-06: with the switches on, these need an elevation; revoke and transfer also a second person.
insert into privileged_action (code, label, permission_code, destructive, elevation_required, two_person, sort_order) values
    ('LICENSE_CHANGE',   'Extend, change, suspend, resume or re-issue a license', 'platform.license.manage', false, true, false, 40),
    ('LICENSE_REVOKE',   'Revoke a license',                                      'platform.license.manage', true,  true, true,  50),
    ('LICENSE_TRANSFER', 'Transfer a license to another business',                'platform.license.manage', true,  true, true,  60);
