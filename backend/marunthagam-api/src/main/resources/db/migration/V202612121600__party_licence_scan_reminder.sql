-- PTY-19: a scan of each party licence, and a note of which expiry reminders were already sent.
-- ⚠ The reminder days (30/15/7, meno.party.licence-reminder.days) are FEATURES.md's figures, not yet confirmed.

alter table party_licence add column scan_file_id uuid references stored_file (id);

create table party_licence_reminder (
    tenant_id   uuid        not null references tenant (id),
    licence_id  uuid        not null references party_licence (id) on delete cascade,
    valid_to    date        not null,
    days_before integer     not null,
    sent_at     timestamptz not null,
    primary key (tenant_id, licence_id, valid_to, days_before),
    constraint ck_party_licence_reminder_days check (days_before between 0 and 365)
);

alter table party_licence_reminder enable row level security;
create policy tenant_isolation on party_licence_reminder using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
