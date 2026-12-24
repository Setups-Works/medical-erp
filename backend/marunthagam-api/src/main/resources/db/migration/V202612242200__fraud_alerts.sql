-- reporting: Insider-fraud detection (/reports/fraud-alerts, SEC-05). Nine rules count what one person did in a window of days (cancelled bills, reprints, discounts that needed approval, returns without a bill,
-- stock write-offs, price changes while a counter shift is open, bills after hours, FEFO overrides) or add it up (cash shortfalls at shift close). A person reaching the rule's threshold raises an alert for the
-- day; the owner works it as a case (open, reviewing, dismissed, confirmed) with notes. The rules and their starting thresholds are reference data (builder's choices, confidence C, RESEARCHED_ANSWERS.md); each
-- business changes, switches off or tightens them in fraud_rule_config.
create table fraud_rule (
    code               varchar(20)   primary key,
    label              varchar(80)   not null,
    description        varchar(200)  not null,
    unit               varchar(6)    not null,
    default_threshold  numeric(18,4) not null,
    default_window     smallint      not null,
    uses_hours         boolean       not null default false,
    default_open_hour  smallint,
    default_close_hour smallint,
    -- The audit entity types a price-change rule watches.
    audit_entities     text[],
    sort_order         integer       not null unique,
    constraint ck_fraud_rule_code check (code ~ '^[A-Z][A-Z_]{1,19}$'),
    constraint ck_fraud_rule_unit check (unit in ('COUNT', 'AMOUNT')),
    constraint ck_fraud_rule_threshold check (default_threshold > 0),
    constraint ck_fraud_rule_window check (default_window between 1 and 90),
    constraint ck_fraud_rule_hours check (not uses_hours or (default_open_hour between 0 and 23 and default_close_hour between 1 and 24 and default_open_hour < default_close_hour))
);
insert into fraud_rule (code, label, description, unit, default_threshold, default_window, uses_hours, default_open_hour, default_close_hour, audit_entities, sort_order) values
    ('VOID', 'Cancelled bills', 'One person cancelled many posted bills.', 'COUNT', 5, 7, false, null, null, null, 1),
    ('REPRINT', 'Reprinted bills', 'One person reprinted many bills (duplicate copies).', 'COUNT', 5, 7, false, null, null, null, 2),
    ('DISCOUNT', 'Discounts that needed approval', 'Many of one person''s bills needed a manager to approve the discount.', 'COUNT', 3, 7, false, null, null, null, 3),
    ('RETURN_NO_BILL', 'Returns without a bill', 'One person posted many sales returns that are not against a bill.', 'COUNT', 3, 7, false, null, null, null, 4),
    ('WRITE_OFF', 'Stock write-offs', 'One person raised many approved stock write-offs.', 'COUNT', 2, 7, false, null, null, null, 5),
    ('PRICE_EDIT', 'Price changes while a shift is open', 'One person changed prices while a counter shift was open.', 'COUNT', 3, 7, false, null, null, array['PRICE_LIST', 'PRICE_RULE', 'CEILING_PRICE', 'SUPPLIER_PRICE', 'RATE_CONTRACT'], 6),
    ('AFTER_HOURS', 'Bills after hours', 'One person posted many bills outside the business hours (India time).', 'COUNT', 3, 7, true, 8, 22, null, 7),
    ('FEFO_OVERRIDE', 'FEFO overrides', 'One person sold from a later-expiry batch ahead of the earliest many times.', 'COUNT', 5, 7, false, null, null, null, 8),
    ('CASH_SHORTFALL', 'Cash shortfalls', 'Counted cash was short of the expected cash at shift close, in total.', 'AMOUNT', 500, 7, false, null, null, null, 9);

create table fraud_rule_config (
    tenant_id  uuid          not null references tenant (id),
    rule_code  varchar(20)   not null references fraud_rule (code),
    enabled    boolean       not null default true,
    threshold  numeric(18,4) not null,
    window_days smallint     not null,
    open_hour  smallint,
    close_hour smallint,
    updated_at timestamptz   not null,
    updated_by uuid,
    version    bigint        not null default 0,
    primary key (tenant_id, rule_code),
    constraint ck_fraud_rule_config_threshold check (threshold > 0 and threshold <= 1000000000),
    constraint ck_fraud_rule_config_window check (window_days between 1 and 90),
    constraint ck_fraud_rule_config_hours check ((open_hour is null and close_hour is null) or (open_hour between 0 and 23 and close_hour between 1 and 24 and open_hour < close_hour))
);
alter table fraud_rule_config enable row level security;
create policy tenant_isolation on fraud_rule_config using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

create table fraud_alert (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    rule_code   varchar(20)   not null references fraud_rule (code),
    user_id     uuid          not null,
    day         date          not null,
    value       numeric(18,4) not null,
    threshold   numeric(18,4) not null,
    window_days smallint      not null,
    detail      varchar(300)  not null,
    status      varchar(10)   not null default 'OPEN',
    decided_by  uuid,
    decided_at  timestamptz,
    created_at  timestamptz   not null,
    updated_at  timestamptz   not null,
    updated_by  uuid,
    version     bigint        not null default 0,
    constraint uq_fraud_alert unique (tenant_id, rule_code, user_id, day),
    constraint ck_fraud_alert_status check (status in ('OPEN', 'REVIEWING', 'DISMISSED', 'CONFIRMED')),
    constraint ck_fraud_alert_decided check ((status in ('DISMISSED', 'CONFIRMED')) = (decided_at is not null and decided_by is not null)),
    constraint ck_fraud_alert_value check (value >= 0 and threshold > 0)
);
create index ix_fraud_alert_tenant on fraud_alert (tenant_id, day desc, id);
create index ix_fraud_alert_open on fraud_alert (tenant_id, status);
alter table fraud_alert enable row level security;
create policy tenant_isolation on fraud_alert using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- Case notes are insert-only: what was said stays.
create table fraud_case_note (
    id         uuid         primary key,
    tenant_id  uuid         not null references tenant (id),
    alert_id   uuid         not null references fraud_alert (id),
    note       varchar(1000) not null,
    kind       varchar(8)   not null default 'NOTE',
    created_at timestamptz  not null,
    created_by uuid         not null,
    constraint ck_fraud_case_note_note check (length(btrim(note)) between 3 and 1000),
    constraint ck_fraud_case_note_kind check (kind in ('NOTE', 'STATUS'))
);
create index ix_fraud_case_note_alert on fraud_case_note (tenant_id, alert_id, created_at);
alter table fraud_case_note enable row level security;
create policy tenant_isolation on fraud_case_note using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
create function fraud_case_note_append_only() returns trigger language plpgsql as $$
begin
    raise exception 'fraud_case_note is append-only';
end $$;
create trigger trg_fraud_case_note_no_change before update or delete on fraud_case_note for each row execute function fraud_case_note_append_only();

insert into permission (code, description) values
    ('reporting.fraud.view', 'See fraud alerts, their case notes and the rules'),
    ('reporting.fraud.manage', 'Run the check, work alerts as cases and change the rules');
insert into role_permission (role, permission_code) values
    ('OWNER', 'reporting.fraud.view'), ('OWNER', 'reporting.fraud.manage'), ('AUDITOR', 'reporting.fraud.view');
