-- AI assistant (AIA-01..11): read-only questions over a business's own data. Off until the owner accepts the notice and
-- switches it on. Only redacted text is kept; every question leaves an audit row without the text.

create table ai_notice (
    version  varchar(20)   primary key,
    body     varchar(2000) not null,
    added_at timestamptz   not null default now()
);
insert into ai_notice (version, body) values ('2026-12',
 'The assistant answers questions about your own shop. When someone asks, the question (with phone numbers, email addresses, Aadhaar or ABHA-like numbers and the names of patients, doctors and (unless you allow it) other parties removed) and the small result of the figures needed to answer it (item names, batches, quantities and amounts) are sent to the AI service provider that runs the language model. Customer, prescription, register, GSTIN, PAN and bank details are never sent. The provider only words the answer: MENO works out every figure, and the assistant cannot change anything. Questions and answers are kept, redacted, for a limited time. You can switch the assistant off at any time.');

create table ai_setting (
    tenant_id          uuid        primary key references tenant (id),
    enabled            boolean     not null default false,
    consent_version    varchar(20) references ai_notice (version),
    consent_by         uuid,
    consent_at         timestamptz,
    send_party_names   boolean     not null default false,
    daily_quota        integer,
    updated_at         timestamptz not null,
    updated_by         uuid,
    version            bigint      not null default 0,
    constraint ck_ai_setting_consent check (not enabled or (consent_version is not null and consent_at is not null and consent_by is not null)),
    constraint ck_ai_setting_quota check (daily_quota is null or daily_quota between 1 and 10000)
);

-- Plan features that raise the questions a person may ask a day; a business gets the highest one its plan has.
create table ai_plan_quota (
    feature       varchar(40) primary key,
    daily_per_user integer    not null,
    constraint ck_ai_plan_quota check (daily_per_user between 1 and 10000)
);
insert into ai_plan_quota (feature, daily_per_user) values ('assistant-plus', 200), ('assistant-pro', 500);

create table ai_suggestion (
    id         integer      primary key,
    permission varchar(80)  not null,
    text       varchar(200) not null,
    sort_order integer      not null
);
insert into ai_suggestion (id, permission, text, sort_order) values
    (1, 'reporting.salesregister.view', 'How were sales this week compared with last week?', 10),
    (2, 'reporting.sales.view', 'Which items sold the most this month?', 20),
    (3, 'reporting.salesregister.view', 'How was today''s money split between cash, UPI and card?', 30),
    (4, 'inventory.stock.view', 'What expires in the next 60 days?', 40),
    (5, 'inventory.stock.view', 'Which items are below their reorder level?', 50),
    (6, 'sales.invoice.create', 'What would 2 strips of a medicine cost?', 60);

create table ai_conversation (
    id         uuid         primary key,
    tenant_id  uuid         not null references tenant (id),
    user_id    uuid         not null,
    branch_id  uuid,
    title      varchar(120) not null,
    created_at timestamptz  not null,
    updated_at timestamptz  not null,
    hidden_at  timestamptz
);
create index ix_ai_conversation_user on ai_conversation (tenant_id, user_id, updated_at desc);

-- Redacted text only.
create table ai_message (
    id              uuid         primary key,
    tenant_id       uuid         not null references tenant (id),
    conversation_id uuid         not null references ai_conversation (id),
    role            varchar(10)  not null,
    body            varchar(4000) not null,
    cards           jsonb        not null default '[]'::jsonb,
    tools           varchar(60)[] not null default '{}',
    rating          smallint,
    rating_note     varchar(300),
    created_at      timestamptz  not null,
    constraint ck_ai_message_role check (role in ('USER', 'ASSISTANT')),
    constraint ck_ai_message_rating check (rating is null or rating in (-1, 1))
);
create index ix_ai_message_conversation on ai_message (tenant_id, conversation_id, created_at);

-- One row per question: who, where, which tools, tokens, time and outcome. No question or answer text.
create table ai_question_log (
    id              uuid        primary key,
    tenant_id       uuid        not null references tenant (id),
    user_id         uuid        not null,
    branch_id       uuid,
    conversation_id uuid        not null,
    idempotency_key varchar(80) not null,
    answer_id       uuid,
    tools           varchar(60)[] not null default '{}',
    tokens_in       integer     not null default 0,
    tokens_out      integer     not null default 0,
    latency_ms      integer     not null default 0,
    model           varchar(80),
    outcome         varchar(12) not null,
    created_at      timestamptz not null,
    constraint uq_ai_question_key unique (tenant_id, user_id, idempotency_key),
    constraint ck_ai_question_outcome check (outcome in ('PENDING', 'ANSWERED', 'GUARDED', 'REFUSED', 'FAILED'))
);
create index ix_ai_question_day on ai_question_log (tenant_id, created_at);

alter table ai_setting enable row level security;
create policy tenant_isolation on ai_setting using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table ai_conversation enable row level security;
create policy tenant_isolation on ai_conversation using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table ai_message enable row level security;
create policy tenant_isolation on ai_message using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table ai_question_log enable row level security;
create policy tenant_isolation on ai_question_log using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('assistant.chat.use', 'Ask the AI assistant about the shop''s own figures'),
    ('assistant.settings.manage', 'Switch the AI assistant on or off and set its limits');
insert into role_permission (role, permission_code) values
    ('OWNER', 'assistant.chat.use'), ('OWNER', 'assistant.settings.manage'),
    ('BRANCH_MANAGER', 'assistant.chat.use'), ('ACCOUNTANT', 'assistant.chat.use');
