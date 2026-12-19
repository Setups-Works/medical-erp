-- Add supplier page, the parts V202612191100 left out:
--  * PTY-20  several bank accounts per supplier (one is the primary the payments page uses) and a UPI ID per account
--  * PTY-21  reminders by email and WhatsApp, and for bills already overdue (every N days after the due date)
--  * PTY-23  a certificate file for the Udyam registration
-- Every extra is configuration: how many accounts (party.bank_max_accounts), how many overdue reminders
-- (party.reminder_overdue_max_sends). WhatsApp goes only to a customer recorded as having agreed to it, and only when a
-- WhatsApp provider is configured (meno.whatsapp.provider, none by default).
-- ⚠ R-64 (UPI ID shape, WhatsApp consent) in RESEARCHED_ANSWERS.md: confidence B/C, @prakalya to sign off.

-- One primary account per supplier (the one payments use); the others are extras.
alter table party_bank_account drop constraint uq_party_bank_account_party;
alter table party_bank_account
    add column is_primary boolean not null default true,
    add column upi_id     varchar(100),
    add constraint ck_party_bank_account_upi check (upi_id is null
        or (upi_id = lower(upi_id) and upi_id ~ '^[a-z0-9][a-z0-9._-]{1,63}@[a-z][a-z0-9]{1,31}$'));
create unique index ux_party_bank_account_primary on party_bank_account (tenant_id, party_id) where is_primary;
create index ix_party_bank_account_party on party_bank_account (tenant_id, party_id);

-- A waiting change is either a replacement of the primary or an extra account.
alter table party_bank_change
    add column kind   varchar(10) not null default 'REPLACE',
    add column upi_id varchar(100),
    add constraint ck_party_bank_change_kind check (kind in ('REPLACE', 'ADD')),
    add constraint ck_party_bank_change_upi check (upi_id is null
        or (upi_id = lower(upi_id) and upi_id ~ '^[a-z0-9][a-z0-9._-]{1,63}@[a-z][a-z0-9]{1,31}$'));

-- Reminder channels and overdue reminders.
alter table party_reminder_rule
    add column via_email           boolean not null default false,
    add column via_whatsapp        boolean not null default false,
    add column whatsapp_opt_in     boolean not null default false,
    add column overdue_every_days  integer,
    add constraint ck_party_reminder_overdue check (overdue_every_days is null or overdue_every_days between 1 and 90),
    add constraint ck_party_reminder_whatsapp_consent check (not via_whatsapp or whatsapp_opt_in);
alter table party_reminder_rule drop constraint ck_party_reminder_channel;
alter table party_reminder_rule add constraint ck_party_reminder_channel
    check (via_in_app or via_sms or via_email or via_whatsapp);
-- An overdue reminder is recorded with a negative day: -7 is the one for 7 days late.
alter table party_reminder_sent drop constraint ck_party_reminder_sent_days;
alter table party_reminder_sent add constraint ck_party_reminder_sent_days check (days_before between -365 and 60);

alter table party add column udyam_file_id uuid references stored_file (id);

insert into setting_definition (key, value_type, list_code, default_value, min_value, max_value, sort_order,
                                label, help, group_code)
select k.key, 'INTEGER', null, k.default_value, k.min_value, k.max_value,
       (select coalesce(max(sort_order), 0) from setting_definition) + k.n, k.label, k.help, 'PARTIES'
  from (values
    ('party.bank_max_accounts', 1, '5', 1, 10, 'Most bank accounts per supplier',
     'How many bank accounts one supplier can have, the main one included.'),
    ('party.reminder_overdue_max_sends', 2, '4', 1, 12, 'Most overdue reminders per bill',
     'A reminder set to repeat after the due date stops after this many messages for one bill.')
  ) as k(key, n, default_value, min_value, max_value, label, help);
