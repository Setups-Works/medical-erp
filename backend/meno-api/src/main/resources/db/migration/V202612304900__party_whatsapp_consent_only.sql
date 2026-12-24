-- party: WhatsApp consent can be recorded on its own, without setting up payment reminders. Such a row has no reminder
-- days; it needs no channel and the reminder job skips it.
alter table party_reminder_rule drop constraint ck_party_reminder_days;
alter table party_reminder_rule add constraint ck_party_reminder_days
    check (cardinality(days_before) between 0 and 5 and 0 <= all (days_before) and 60 >= all (days_before));
alter table party_reminder_rule drop constraint ck_party_reminder_channel;
alter table party_reminder_rule add constraint ck_party_reminder_channel
    check (cardinality(days_before) = 0 or via_in_app or via_sms or via_email or via_whatsapp);
