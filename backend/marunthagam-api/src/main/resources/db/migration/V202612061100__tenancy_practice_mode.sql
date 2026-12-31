-- tenancy: practice mode (AUT-12, ONBOARDING.md step 13 / rule 5). This is the HONEST FOUNDATION only: the session
-- lifecycle plus the guided-tour definition and progress. Billing, purchase, returns and the day book do not exist yet,
-- and the shared masters (item, party) carry no practice flag, so NO sample medicines, supplier or customer, NO practice
-- company row and NO practice bills are created here (they would mix into the pharmacy's real data; rule 5).
-- Each tour step is "not available" until its module ships; that module's migration flips `available` to true. The
-- modules that later create practice documents own the practice flag and the report exclusion; go-live deleting the
-- practice company is not built either.
--
-- Rules marked "mine" are this task's own choices; Prakalya (BA) to confirm:
--   * one ACTIVE practice session per business; starting again after it ended makes a new session;
--   * tour steps can be marked done in any order, and only while their module exists (available);
--   * ending a session clears nothing else and marks the onboarding step PRACTICE done.

create table practice_session (
    id          uuid         primary key,
    tenant_id   uuid         not null references tenant (id),
    status      varchar(10)  not null default 'ACTIVE',
    started_at  timestamptz  not null,
    started_by  uuid,
    ended_at    timestamptz,
    ended_by    uuid,
    created_at  timestamptz  not null,
    created_by  uuid,
    updated_at  timestamptz  not null,
    updated_by  uuid,
    version     bigint       not null default 0,
    constraint ck_practice_session_status check (status in ('ACTIVE', 'ENDED')),
    -- An ended session says when; an active one has no end.
    constraint ck_practice_session_ended check ((status = 'ENDED') = (ended_at is not null)),
    constraint ck_practice_session_order check (ended_at is null or ended_at >= started_at),
    -- Lets practice_progress point at its own tenant's session only.
    constraint uq_practice_session_tenant unique (id, tenant_id)
);

-- At most one active session per tenant (the API's 409 PRACTICE_ALREADY_ACTIVE is backed by this).
create unique index ux_practice_session_active on practice_session (tenant_id) where status = 'ACTIVE';
create index ix_practice_session_tenant_started on practice_session (tenant_id, started_at desc);

alter table practice_session enable row level security;
create policy tenant_isolation on practice_session using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- Platform list (no tenant, like onboarding_step): the guided tour. Titles come from ONBOARDING.md step 13.
create table practice_tour_step (
    code           varchar(30)   primary key,
    sort_order     integer       not null unique,
    title          varchar(100)  not null,
    description    varchar(300)  not null,
    needs_feature  varchar(60)   not null,
    available      boolean       not null default false,
    constraint ck_practice_tour_step_code check (code ~ '^[A-Z][A-Z_]{1,29}$'),
    constraint ck_practice_tour_step_order check (sort_order > 0),
    constraint ck_practice_tour_step_title check (title = btrim(title) and char_length(title) >= 1)
);

insert into practice_tour_step (code, sort_order, title, description, needs_feature, available) values
    ('PURCHASE', 1, 'Make a purchase', 'Receive practice stock from a practice supplier.', 'purchase', false),
    ('BILL', 2, 'Bill at the counter with F2, F9, F10', 'Make a practice bill using the counter keys.', 'billing', false),
    ('RETURN', 3, 'Return an item', 'Take back an item from a practice bill.', 'sales return', false),
    ('DAY_BOOK', 4, 'See the day book', 'See your practice day in the day book.', 'day book', false);

-- Which tour steps a session has completed. Insert-only (completed_at / completed_by are its audit columns).
create table practice_progress (
    session_id    uuid         not null,
    step_code     varchar(30)  not null references practice_tour_step (code),
    tenant_id     uuid         not null references tenant (id),
    completed_at  timestamptz  not null,
    completed_by  uuid,
    primary key (session_id, step_code),
    constraint fk_practice_progress_session foreign key (session_id, tenant_id)
        references practice_session (id, tenant_id)
);

create index ix_practice_progress_tenant on practice_progress (tenant_id, session_id);

alter table practice_progress enable row level security;
create policy tenant_isolation on practice_progress using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- The onboarding step is built now; it stays optional (ONBOARDING.md rule 2).
update onboarding_step set available = true where code = 'PRACTICE';

-- Permissions (ADR-0014). PAGES.md: the page is for OW BM PH BO. The onboarding permissions are owner-only, so the
-- page has its own pair, like Devices: everyone on the page can look, owner and branch manager can change.
insert into permission (code, description) values
    ('tenancy.practice.view', 'See practice mode and the guided tour'),
    ('tenancy.practice.manage', 'Start and end practice mode and mark tour steps done');

insert into role_permission (role, permission_code) values
    ('OWNER', 'tenancy.practice.view'),
    ('OWNER', 'tenancy.practice.manage'),
    ('ADMIN', 'tenancy.practice.view'),
    ('ADMIN', 'tenancy.practice.manage'),
    ('BRANCH_MANAGER', 'tenancy.practice.view'),
    ('BRANCH_MANAGER', 'tenancy.practice.manage'),
    ('PHARMACIST', 'tenancy.practice.view'),
    ('BILLING_OPERATOR', 'tenancy.practice.view');
