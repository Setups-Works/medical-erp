-- Add supplier page: PTY-20 bank changes approved by a second person, PTY-21 payment reminders, PTY-22 income-tax
-- fields, PTY-23 MSME details. Every rule here is configuration and OFF until someone confirms it:
--   party.bank_approval_enabled   a bank change waits for a second person (maker-checker)
--   party.payment_reminders_enabled  the daily reminder job (a customer SMS goes to a third party)
--   party.msme_tracking_enabled   the MSME payables-due report
--   party.msme_default_days / party.msme_max_days   MSMED Act s.15: 15 days without a written agreement, at most 45 with one
-- ⚠ Prakalya / the CA to confirm: the TDS section list, the MSME limits (R-63 in RESEARCHED_ANSWERS.md, confidence B)
-- and who approves bank changes.

insert into lookup_option (list_code, code, label, sort_order) values
    ('tds_section', '194Q', '194Q - purchase of goods', 1),
    ('tds_section', '194C', '194C - contractors', 2),
    ('tds_section', '194H', '194H - commission or brokerage', 3),
    ('tds_section', '194I', '194I - rent', 4),
    ('tds_section', '194J', '194J - professional or technical fees', 5),
    ('tds_section', '194A', '194A - interest other than on securities', 6);

-- PTY-22 / PTY-23: on the party itself, so its version guards them like the interest columns.
alter table party
    add column pan                  varchar(10),
    add column related_party        boolean not null default false,
    add column tds_applicable       boolean not null default false,
    add column tds_section          varchar(50),
    add column tds_section_list     varchar(50) generated always as ('tds_section') stored,
    add column msme_category        varchar(50),
    add column msme_category_list   varchar(50) generated always as ('msme_category') stored,
    add column udyam_no             varchar(30),
    add column msme_agreement_days  integer,
    add constraint ck_party_pan check (pan is null or pan ~ '^[A-Z]{5}[0-9]{4}[A-Z]$'),
    -- A section only when tax is deducted, and a section whenever it is.
    add constraint ck_party_tds_pair check (tds_applicable = (tds_section is not null)),
    add constraint ck_party_udyam check (udyam_no is null or udyam_no ~ '^UDYAM-[A-Z]{2}-[0-9]{2}-[0-9]{7}$'),
    add constraint ck_party_udyam_category check (udyam_no is null or msme_category in ('MICRO', 'SMALL', 'MEDIUM')),
    add constraint ck_party_msme_agreement check (msme_agreement_days is null
        or (msme_agreement_days between 1 and 45 and msme_category in ('MICRO', 'SMALL'))),
    add constraint fk_party_tds_section foreign key (tds_section_list, tds_section) references lookup_option (list_code, code),
    add constraint fk_party_msme_category foreign key (msme_category_list, msme_category) references lookup_option (list_code, code);

-- PTY-20: a bank change that waits for a second person. The number stays sealed (bound to target_account_id, so
-- approving copies the sealed bytes and never opens them). One waiting request per supplier; the person who asked
-- can't be the one who approves.
create table party_bank_change (
    id                   uuid          primary key,
    tenant_id            uuid          not null references tenant (id),
    party_id             uuid          not null,
    target_account_id    uuid          not null,
    base_version         bigint,
    holder_name          varchar(200)  not null,
    ifsc                 char(11)      not null,
    bank_name            varchar(200)  not null,
    branch_name          varchar(200)  not null,
    account_ciphertext   bytea         not null,
    account_nonce        bytea         not null,
    account_wrapped_key  bytea         not null,
    key_id               varchar(100)  not null,
    account_last4        char(4)       not null,
    status               varchar(10)   not null default 'PENDING',
    requested_by         uuid          not null,
    requested_at         timestamptz   not null,
    decided_by           uuid,
    decided_at           timestamptz,
    decision_note        varchar(300),
    created_at           timestamptz   not null,
    created_by           uuid,
    updated_at           timestamptz   not null,
    updated_by           uuid,
    version              bigint        not null default 0,
    constraint fk_party_bank_change_party foreign key (party_id, tenant_id) references party (id, tenant_id),
    constraint ck_party_bank_change_status check (status in ('PENDING', 'APPROVED', 'REJECTED', 'WITHDRAWN')),
    constraint ck_party_bank_change_ifsc check (ifsc ~ '^[A-Z]{4}0[A-Z0-9]{6}$'),
    constraint ck_party_bank_change_last4 check (account_last4 ~ '^[0-9]{4}$'),
    constraint ck_party_bank_change_note check (decision_note is null or (decision_note = btrim(decision_note)
        and char_length(decision_note) >= 1 and decision_note !~ '[[:cntrl:]]')),
    constraint ck_party_bank_change_decided check ((status = 'PENDING') = (decided_at is null)),
    constraint ck_party_bank_change_checker check (status in ('PENDING', 'WITHDRAWN') or decided_by is distinct from requested_by)
);
create unique index ux_party_bank_change_pending on party_bank_change (tenant_id, party_id) where status = 'PENDING';
create index ix_party_bank_change_party on party_bank_change (tenant_id, party_id, requested_at desc);
alter table party_bank_change enable row level security;
create policy tenant_isolation on party_bank_change using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- PTY-21: when to remind about a party's bills, and which reminders were already sent.
create table party_reminder_rule (
    tenant_id    uuid         not null references tenant (id),
    party_id     uuid         not null,
    days_before  integer[]    not null,
    via_in_app   boolean      not null default true,
    via_sms      boolean      not null default false,
    created_at   timestamptz  not null,
    created_by   uuid,
    updated_at   timestamptz  not null,
    updated_by   uuid,
    version      bigint       not null default 0,
    primary key (tenant_id, party_id),
    constraint fk_party_reminder_rule_party foreign key (party_id, tenant_id) references party (id, tenant_id),
    constraint ck_party_reminder_days check (cardinality(days_before) between 1 and 5
        and 0 <= all (days_before) and 60 >= all (days_before)),
    constraint ck_party_reminder_channel check (via_in_app or via_sms)
);
alter table party_reminder_rule enable row level security;
create policy tenant_isolation on party_reminder_rule using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

create table party_reminder_sent (
    tenant_id    uuid         not null references tenant (id),
    party_id     uuid         not null,
    doc_id       uuid         not null,
    due_date     date         not null,
    days_before  integer      not null,
    sent_at      timestamptz  not null,
    primary key (tenant_id, party_id, doc_id, due_date, days_before),
    constraint fk_party_reminder_sent_party foreign key (party_id, tenant_id) references party (id, tenant_id),
    constraint ck_party_reminder_sent_days check (days_before between 0 and 60)
);
alter table party_reminder_sent enable row level security;
create policy tenant_isolation on party_reminder_sent using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('party.bank.approve', 'Approve or reject a change to a supplier''s bank account that someone else asked for'),
    ('party.tax.manage', 'Set the income-tax and MSME details of a supplier or customer'),
    ('party.reminder.manage', 'Set when payment reminders go out for a supplier or customer');
insert into role_permission (role, permission_code) values
    ('OWNER', 'party.bank.approve'),
    ('OWNER', 'party.tax.manage'), ('ACCOUNTANT', 'party.tax.manage'),
    ('OWNER', 'party.reminder.manage'), ('ACCOUNTANT', 'party.reminder.manage');

insert into setting_definition (key, value_type, list_code, default_value, min_value, max_value, sort_order,
                                label, help, group_code)
select k.key, k.value_type, null, k.default_value, k.min_value, k.max_value,
       (select coalesce(max(sort_order), 0) from setting_definition) + k.n, k.label, k.help, 'PARTIES'
  from (values
    ('party.bank_approval_enabled', 1, 'BOOLEAN', 'false', null::integer, null::integer, 'A second person approves bank changes',
     'A change to a supplier''s bank account waits until someone else with approval rights accepts it, so one person cannot redirect a payment alone. The old account stays in use until then.'),
    ('party.payment_reminders_enabled', 2, 'BOOLEAN', 'false', null, null, 'Payment reminders',
     'Sends the reminders set on a supplier or customer: a notice to your team, and an SMS to a customer who has a phone number. Off until you are sure you want customers to be messaged.'),
    ('party.msme_tracking_enabled', 3, 'BOOLEAN', 'false', null, null, 'Track payments due to micro and small suppliers',
     'Shows the MSME payables report: bills to micro and small suppliers that are past the legal payment limit. Off until your accountant confirms the limits below.'),
    ('party.msme_default_days', 4, 'INTEGER', '15', 1, 45, 'MSME payment limit without a written agreement (days)',
     'MSMED Act section 15: pay a micro or small supplier within 15 days of accepting the goods when there is no written agreement.'),
    ('party.msme_max_days', 5, 'INTEGER', '45', 1, 45, 'MSME payment limit with a written agreement (days)',
     'MSMED Act section 15: even with a written agreement the limit is 45 days.')
  ) as k(key, n, value_type, default_value, min_value, max_value, label, help);
