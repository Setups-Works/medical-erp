-- approval: approval workflows (PLT-19, /admin/approvals?type=purchase).
-- A business chooses, per approval type, whether a document above a value needs a second person's approval and the value.
-- When such a document is about to be acted on (a purchase order issued), a request is made and the document waits until an
-- approver decides. The type list is configuration: a module that adds a new kind of approval (discount, credit limit, stock
-- adjustment, returns) adds its row to approval_type and calls the gate; nothing about the types is in code.
-- Rules marked "mine" are the builder's (RESEARCHED_ANSWERS.md).

create table approval_type (
    code           varchar(30)  primary key,
    label          varchar(80)  not null,
    entity_type    varchar(30)  not null,
    amount_based   boolean      not null default true,
    sort_order     integer      not null default 100,
    constraint ck_approval_type_code check (code ~ '^[A-Z][A-Z_]{1,29}$')
);
insert into approval_type (code, label, entity_type, amount_based, sort_order) values
    ('PURCHASE', 'Purchase above a value', 'PURCHASE_ORDER', true, 10);

create table approval_rule (
    id                   uuid          primary key,
    tenant_id            uuid          not null references tenant (id),
    approval_type        varchar(30)   not null references approval_type (code),
    enabled              boolean       not null default false,
    threshold            numeric(18,4) not null,
    allow_self_approval  boolean       not null default false,
    created_at           timestamptz   not null,
    created_by           uuid,
    updated_at           timestamptz   not null,
    updated_by           uuid,
    version              bigint        not null default 0,
    constraint uq_approval_rule unique (tenant_id, approval_type),
    constraint ck_approval_rule_threshold check (threshold >= 0 and threshold < 10000000000)
);

create table approval_request (
    id               uuid          primary key,
    tenant_id        uuid          not null references tenant (id),
    approval_type    varchar(30)   not null references approval_type (code),
    entity_id        uuid          not null,
    entity_no        varchar(40),
    branch_id        uuid,
    amount           numeric(18,4) not null,
    summary          varchar(200)  not null,
    status           varchar(10)   not null default 'PENDING',
    requested_by     uuid          not null,
    requested_at     timestamptz   not null,
    decided_by       uuid,
    decided_at       timestamptz,
    decision_note    varchar(200),
    created_at       timestamptz   not null,
    created_by       uuid,
    updated_at       timestamptz   not null,
    updated_by       uuid,
    version          bigint        not null default 0,
    constraint ck_approval_request_status check (status in ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
    constraint ck_approval_request_amount check (amount >= 0),
    constraint ck_approval_request_summary check (summary = btrim(summary) and char_length(summary) >= 1 and summary !~ '[[:cntrl:]]'),
    constraint ck_approval_request_decided check ((status in ('APPROVED', 'REJECTED', 'CANCELLED')) = (decided_at is not null)
        and (status in ('APPROVED', 'REJECTED', 'CANCELLED')) = (decided_by is not null)),
    constraint ck_approval_request_note check ((status = 'REJECTED') <= (decision_note is not null)
        and (decision_note is null or (char_length(decision_note) <= 200 and decision_note !~ '[[:cntrl:]]')))
);
-- One live request per document: a pending or approved one blocks making another.
create unique index ux_approval_request_live on approval_request (tenant_id, approval_type, entity_id) where status in ('PENDING', 'APPROVED');
create index ix_approval_request_list on approval_request (tenant_id, approval_type, status, requested_at desc);

alter table approval_rule enable row level security;
create policy tenant_isolation on approval_rule using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table approval_request enable row level security;
create policy tenant_isolation on approval_request using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- PAGES.md: Purchase approval is for OW BM. Deciding and changing the rules are separate permissions.
insert into permission (code, description) values
    ('approval.request.view', 'See approval requests and the approval rules'),
    ('approval.request.decide', 'Approve or reject requests raised by someone else'),
    ('approval.rule.manage', 'Switch an approval on or off and set the value above which it is needed');
insert into role_permission (role, permission_code) values
    ('OWNER', 'approval.request.view'), ('OWNER', 'approval.request.decide'), ('OWNER', 'approval.rule.manage'),
    ('BRANCH_MANAGER', 'approval.request.view'), ('BRANCH_MANAGER', 'approval.request.decide');
