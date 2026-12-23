-- ENG-02: customer feedback after purchase. The bill's WhatsApp message carries a private link; what the customer
-- writes there is kept against that bill.
create table crm_feedback_setting (
    tenant_id  uuid         primary key references tenant (id),
    enabled    boolean      not null default false,
    template   varchar(80),
    link_days  integer      not null default 30,
    question   varchar(200) not null default 'How was your visit?',
    updated_at timestamptz  not null,
    updated_by uuid,
    constraint ck_crm_feedback_days check (link_days between 1 and 365),
    constraint ck_crm_feedback_question check (length(btrim(question)) between 1 and 200),
    constraint ck_crm_feedback_enabled check (not enabled or template is not null)
);

create table crm_feedback (
    id           uuid         primary key,
    tenant_id    uuid         not null references tenant (id),
    branch_id    uuid         not null references branch (id),
    invoice_id   uuid         not null references sales_invoice (id),
    party_id     uuid         not null references party (id),
    token_hash   char(64)     not null,
    created_at   timestamptz  not null,
    expires_at   timestamptz  not null,
    rating       smallint,
    comment      varchar(1000),
    submitted_at timestamptz,
    status       varchar(10)  not null default 'NEW',
    staff_note   varchar(300),
    handled_by   uuid,
    handled_at   timestamptz,
    version      bigint       not null default 0,
    constraint uq_crm_feedback_invoice unique (tenant_id, invoice_id),
    constraint uq_crm_feedback_token unique (token_hash),
    constraint ck_crm_feedback_rating check (rating is null or rating between 1 and 5),
    constraint ck_crm_feedback_submitted check ((rating is null) = (submitted_at is null)),
    constraint ck_crm_feedback_comment check (comment is null or submitted_at is not null),
    constraint ck_crm_feedback_status check (status in ('NEW', 'SEEN', 'RESOLVED'))
);
create index ix_crm_feedback_tenant on crm_feedback (tenant_id, submitted_at desc);

alter table crm_feedback_setting enable row level security;
create policy tenant_isolation on crm_feedback_setting using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table crm_feedback enable row level security;
create policy tenant_isolation on crm_feedback using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('crm.feedback.view', 'Read customer feedback'),
    ('crm.feedback.manage', 'Switch feedback links on or off and follow up on feedback');
insert into role_permission (role, permission_code) values
    ('OWNER', 'crm.feedback.view'), ('OWNER', 'crm.feedback.manage'),
    ('BRANCH_MANAGER', 'crm.feedback.view'), ('BRANCH_MANAGER', 'crm.feedback.manage');
