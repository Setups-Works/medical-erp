-- notification: ready-made wording for every WhatsApp message a business can send, to copy into its own template list
-- (ADR-0032). A platform list, the same for every business: it holds no business data. The names marked automatic are
-- the ones the server looks for by default; the others are chosen on the screen named in used_on.
-- Each body uses exactly the values that message fills, in order, so it can also be registered with Meta as it is.
create table whatsapp_library_template (
    code        varchar(30)   primary key,
    sort_order  integer       not null unique,
    area        varchar(30)   not null,
    used_for    varchar(80)   not null,
    name        varchar(80)   not null unique,
    category    varchar(14)   not null,
    body        varchar(1024) not null,
    values_hint varchar(200)  not null,
    used_on     varchar(80)   not null,
    automatic   boolean       not null,
    -- False: the wording works on a linked phone only (the number of values varies, so Meta cannot approve it).
    cloud_ready boolean       not null default true,
    constraint ck_whatsapp_library_name check (name ~ '^[a-z0-9_]{1,80}$'),
    constraint ck_whatsapp_library_category check (category in ('UTILITY', 'MARKETING', 'AUTHENTICATION', 'SERVICE')),
    constraint ck_whatsapp_library_route check (used_on ~ '^/[a-z0-9/-]*$')
);

insert into whatsapp_library_template
    (code, sort_order, area, used_for, name, category, body, values_hint, used_on, automatic, cloud_ready) values
('BILL', 10, 'Sales', 'Bill shared with a customer', 'bill_ready', 'UTILITY',
 'Hello {{1}}, your bill {{2}} for Rs {{3}} is ready. Thank you for shopping with us.',
 'customer name, bill number, total', '/admin/integrations/whatsapp', false, true),
('BILL_FEEDBACK', 20, 'Sales', 'Bill with a feedback link', 'bill_feedback', 'UTILITY',
 'Hello {{1}}, your bill {{2}} for Rs {{3}} is ready. Please tell us how we did: {{4}} Thank you.',
 'customer name, bill number, total, feedback link', '/crm/feedback', false, true),
('STOCK_AVAILABLE', 30, 'Purchase and stock', 'Requested medicine is in stock', 'meno_stock_available', 'UTILITY',
 'Hello {{1}}, {{2}} that you asked for is now available at {{3}}. Please visit us.',
 'customer name, medicine, shop', '/crm/stock-requests', true, true),
('PAYMENT_REMINDER', 40, 'Money', 'Payment reminder for a bill', 'payment_reminder', 'UTILITY',
 'Reminder: bill {{1}} has Rs {{2}} to be paid, due on {{3}}. Please ignore this if you have already paid.',
 'bill number, amount due, due date', '/masters/customers', true, true),
('ACCOUNT_STATEMENT', 50, 'Money', 'Account statement', 'account_statement', 'UTILITY',
 'Hello {{1}}, your account statement for {{2}} shows a closing balance of {{3}}. Thank you.',
 'party name, period, closing balance', '/masters/customers', true, true),
('REFILL', 60, 'Customers', 'Refill reminder', 'refill_reminder', 'UTILITY',
 'Hello {{1}}, it may be time for your refill. Please visit us or reply to this message.',
 'customer name', '/crm/reminders', false, true),
('DOSE', 70, 'Customers', 'Dose-time reminder', 'dose_reminder', 'UTILITY',
 'Hello {{1}}, a reminder to take {{2}} at {{3}}. Stay well.',
 'customer name, medicine, time', '/crm/reminders', false, true),
('BIRTHDAY', 80, 'Customers', 'Birthday greeting', 'birthday_wish', 'MARKETING',
 'Happy birthday {{1}}! Wishing you good health from all of us.',
 'customer name', '/crm/greetings', false, true),
('ANNIVERSARY', 90, 'Customers', 'Anniversary greeting', 'anniversary_wish', 'MARKETING',
 'Happy anniversary {{1}}! Warm wishes from all of us.',
 'customer name', '/crm/greetings', false, true),
('FESTIVAL', 100, 'Customers', 'Festival greeting', 'festival_wish', 'MARKETING',
 'Hello {{1}}, warm festival wishes to you and your family from all of us.',
 'customer name', '/crm/greetings', false, true),
('CAMPAIGN', 110, 'Customers', 'Offer campaign', 'shop_offer', 'MARKETING',
 'Hello {{1}}, we have new offers at our shop. Visit us to know more. Reply STOP to stop these messages.',
 'customer name', '/admin/integrations/whatsapp', false, true),
('OWNER_DIGEST', 120, 'Owner', 'Daily summary to the owner', 'owner_daily_digest', 'UTILITY',
 '{{message}}',
 'the whole summary, as chosen on the digest screen', '/admin/notifications/digest', true, false);
