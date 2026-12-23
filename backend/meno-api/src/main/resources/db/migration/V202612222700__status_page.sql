-- platform: public status page and maintenance notices (ADM-16; /status and the in-app banner).
--
-- MENO-wide, not tenant-owned. Staff (platform.security.manage) write incidents and planned maintenance; anyone may
-- read the rows marked published, and the updates that belong to them, nothing else. A notice is never deleted:
-- unpublish a mistake. An incident is closed by an update in state RESOLVED (which sets ends_at); a maintenance
-- window is SCHEDULED or CANCELLED, and whether it is upcoming, running or over is derived from the clock.
-- How far ahead maintenance must be announced (72 h) is configuration, checked in the service.

create table status_notice (
    id          uuid         primary key,
    kind        varchar(12)  not null,
    title       varchar(120) not null,
    impact      varchar(5)   not null,
    state       varchar(13)  not null,
    starts_at   timestamptz  not null,
    ends_at     timestamptz,
    published   boolean      not null default false,
    created_at  timestamptz  not null default now(),
    created_by  uuid,
    updated_at  timestamptz  not null default now(),
    updated_by  uuid,
    version     bigint       not null default 1,
    constraint ck_status_notice_kind check (kind in ('INCIDENT', 'MAINTENANCE')),
    constraint ck_status_notice_impact check (impact in ('NONE', 'MINOR', 'MAJOR')),
    constraint ck_status_notice_state check (
        (kind = 'INCIDENT' and state in ('INVESTIGATING', 'IDENTIFIED', 'MONITORING', 'RESOLVED'))
        or (kind = 'MAINTENANCE' and state in ('SCHEDULED', 'CANCELLED'))),
    constraint ck_status_notice_title check (length(btrim(title)) between 3 and 120),
    constraint ck_status_notice_window check (ends_at is null or ends_at > starts_at),
    constraint ck_status_notice_maintenance_end check (kind <> 'MAINTENANCE' or ends_at is not null),
    constraint ck_status_notice_resolved check (kind <> 'INCIDENT' or ((state = 'RESOLVED') = (ends_at is not null)))
);
create index ix_status_notice_published on status_notice (published, starts_at desc);

create table status_notice_update (
    id          uuid         primary key,
    notice_id   uuid         not null references status_notice (id),
    state       varchar(13)  not null,
    message     varchar(1000) not null,
    at          timestamptz  not null,
    created_by  uuid,
    constraint ck_status_notice_update_message check (length(btrim(message)) between 3 and 1000)
);
create index ix_status_notice_update_notice on status_notice_update (notice_id, at);

alter table status_notice enable row level security;
create policy read_published on status_notice for select using (published);
create policy platform_all on status_notice for all using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());

alter table status_notice_update enable row level security;
create policy read_published on status_notice_update for select
    using (exists (select 1 from status_notice n where n.id = notice_id and n.published));
create policy platform_all on status_notice_update for all using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
