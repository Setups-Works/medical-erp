-- notification: the wording of every email Marunthagam sends (/platform/email-templates).
--
-- Marunthagam-wide, not tenant-owned: staff (platform.email.manage) change it, the mail sender reads it for every
-- business. The default_* columns are the shipped wording; subject / heading / body / button_label hold the staff's own
-- wording and are empty until someone changes it, so "Use the original" only clears them. The design (colours, card,
-- button) is code: notification EmailRenderer.
--
-- Body format: blank line = new paragraph, "- " = list, "Label | value" = detail row (left out when the value is empty),
-- "> " = highlighted box, **bold**, {{name}} = a value from `variables`.
create table email_template (
    code             varchar(40)   primary key,
    category         varchar(40)   not null,
    label            varchar(80)   not null,
    description      varchar(200)  not null,
    sort_order       integer       not null unique,
    has_button       boolean       not null default false,
    default_subject  varchar(200)  not null,
    default_heading  varchar(150)  not null,
    default_body     varchar(5000) not null,
    default_button   varchar(40),
    subject          varchar(200),
    heading          varchar(150),
    body             varchar(5000),
    button_label     varchar(40),
    variables        jsonb         not null default '[]',
    updated_at       timestamptz   not null default now(),
    updated_by       uuid,
    version          bigint        not null default 1,
    constraint ck_email_template_code check (code ~ '^[A-Z][A-Z_]{1,39}$'),
    constraint ck_email_template_variables check (jsonb_typeof(variables) = 'array'),
    constraint ck_email_template_default_button check (has_button = (default_button is not null)),
    constraint ck_email_template_own check (
        (subject is null and heading is null and body is null and button_label is null)
        or (length(btrim(subject)) >= 3 and subject !~ '[[:cntrl:]]' and length(btrim(heading)) >= 2
            and heading !~ '[[:cntrl:]]' and length(btrim(body)) >= 10
            and has_button = (button_label is not null) and (button_label is null or length(btrim(button_label)) >= 2)))
);
alter table email_template enable row level security;
create policy read_all on email_template for select using (true);
create policy platform_write on email_template for update using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());

-- The lines under every email. One row.
create table email_layout (
    id             smallint     primary key default 1,
    footer_text    varchar(500) not null,
    support_email  varchar(254),
    updated_at     timestamptz  not null default now(),
    updated_by     uuid,
    version        bigint       not null default 1,
    constraint ck_email_layout_one check (id = 1),
    constraint ck_email_layout_footer check (length(btrim(footer_text)) >= 3),
    constraint ck_email_layout_support check (support_email is null or support_email ~ '^[a-z0-9._%+-]+@[a-z0-9-]+(\.[a-z0-9-]+)+$')
);
alter table email_layout enable row level security;
create policy read_all on email_layout for select using (true);
create policy platform_write on email_layout for update using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
insert into email_layout (footer_text) values ('Sent with Marunthagam, pharmacy software by Setups Works.');

insert into platform_permission (code, label, sort_order) values
    ('platform.email.manage', 'See and change the wording of the emails Marunthagam sends', 840);
insert into platform_user_permission (user_id, permission_code)
    select user_id, 'platform.email.manage' from platform_user_permission
    where permission_code = 'platform.customer.manage'
    on conflict do nothing;

insert into email_template (code, category, label, description, sort_order, has_button, default_subject, default_heading, default_body, default_button, variables) values
('EMAIL_VERIFICATION', 'Account', 'Confirm email address', 'Sent when someone signs up or asks for a new confirmation link.', 10, true,
 'Confirm your email for Marunthagam', 'Confirm your email',
 E'Hello {{name}},\n\nPlease confirm your email address for Marunthagam with the button below.\n\nThe link works for {{hours}} hours. If you did not create a Marunthagam account, ignore this email.',
 'Confirm email',
 '[{"name":"name","label":"Person''s name","sample":"Priya Raman"},{"name":"hours","label":"Hours the link works","sample":"24"}]'),
('PASSWORD_RESET', 'Account', 'Reset password', 'Sent when someone asks to reset their password.', 20, true,
 'Reset your Marunthagam password', 'Reset your password',
 E'Hello {{name}},\n\nSomeone asked to reset the password of your Marunthagam account. Choose a new password with the button below.\n\nThe link works once and only for {{minutes}} minutes. If you did not ask for this, ignore this email: your password stays the same.',
 'Choose a new password',
 '[{"name":"name","label":"Person''s name","sample":"Priya Raman"},{"name":"minutes","label":"Minutes the link works","sample":"30"}]'),
('TEAM_INVITATION', 'Account', 'Team invitation', 'Sent when an owner invites someone to their business.', 30, true,
 'You''re invited to join {{business}} on Marunthagam', 'Join {{business}}',
 E'Hello {{name}},\n\n{{invitedBy}} has invited you to Marunthagam as **{{role}}**. Set your password with the button below to join.\n\nThe link works for {{days}} days. If you weren''t expecting this, ignore this email.',
 'Accept invitation',
 '[{"name":"name","label":"Person''s name","sample":"Karthik S"},{"name":"business","label":"Business name","sample":"Sri Murugan Medicals"},{"name":"invitedBy","label":"Who invited them","sample":"Priya Raman from Sri Murugan Medicals"},{"name":"role","label":"Role","sample":"Pharmacist"},{"name":"days","label":"Days the link works","sample":"7"}]'),
('SECURITY_ALERT', 'Account', 'Sign-in alert', 'Sent when a sign-in looks unusual.', 40, false,
 '{{title}}', '{{title}}',
 E'{{message}}\n\nIf this was not you, change your password and tell the business owner.', null,
 '[{"name":"title","label":"What happened","sample":"New device signed in"},{"name":"message","label":"Details","sample":"Your account was used on a new device on 30-12-2026 at 10:42.","required":true}]'),
('NOTIFICATION_ALERT', 'Notifications', 'Business alert', 'Low stock, expiry and other alerts a person chose to get by email.', 50, false,
 '{{title}}', '{{title}}', E'{{message}}', null,
 '[{"name":"title","label":"Alert title","sample":"12 medicines are low on stock"},{"name":"message","label":"Details","sample":"Open the reorder list to see them.","required":true}]'),
('OWNER_DIGEST', 'Notifications', 'Daily owner digest', 'The end-of-day summary an owner switched on.', 60, false,
 'Daily digest: {{date}}', 'Your day on {{date}}',
 E'{{figures}}\n\nSent automatically by Marunthagam.', null,
 '[{"name":"date","label":"Day","sample":"30-12-2026"},{"name":"figures","label":"The chosen figures","sample":"Sales: Rs 48,250.00 (132 bills)\nCollections: Rs 45,100.00\nLow stock: 12 medicines at or below their reorder level","required":true}]'),
('TEST_EMAIL', 'Notifications', 'Test email', 'Sent from a business''s email settings to check that email works.', 70, false,
 'Marunthagam test email', 'Email is working',
 E'This is a test email from Marunthagam. If you can read it, email notifications can reach you.', null, '[]'),
('PAYMENT_REMINDER', 'Customers and suppliers', 'Payment reminder', 'Sent to a customer before or after a bill is due.', 80, false,
 'Payment reminder: bill {{billNo}}', 'Payment reminder',
 E'Bill {{billNo}} is due {{due}}. {{request}}\n\nBill | {{billNo}}\nAmount | Rs {{amount}}\nDue date | {{dueDate}}', null,
 '[{"name":"billNo","label":"Bill number","sample":"INV/26-27/000123","required":true},{"name":"amount","label":"Amount due","sample":"12,480.00","required":true},{"name":"due","label":"When it is due, in words","sample":"on 05-01-2027"},{"name":"dueDate","label":"Due date","sample":"05-01-2027"},{"name":"request","label":"Pay on time, or pay now when overdue","sample":"Please pay on time."}]'),
('ACCOUNT_STATEMENT', 'Customers and suppliers', 'Account statement', 'Sent to a customer or supplier with the statement PDF.', 90, false,
 'Account statement from {{business}}', 'Account statement',
 E'Dear {{partyName}},\n\nPlease find attached your account statement.\n\nPeriod | {{period}}\nClosing balance | {{closingBalance}}\n\nIf anything looks different from your records, please tell us.\n\n{{business}}', null,
 '[{"name":"partyName","label":"Customer or supplier","sample":"Anbu Pharmacy"},{"name":"business","label":"Business name","sample":"Sri Murugan Medicals"},{"name":"period","label":"Period","sample":"01-12-2026 to 31-12-2026"},{"name":"closingBalance","label":"Closing balance","sample":"Rs 18,240.00 Dr"}]'),
('CUSTOMER_REGISTRATION', 'Customers and suppliers', 'Customer registration link', 'Asks a new customer to fill in their business details.', 100, true,
 'Please register with {{business}}', 'Register with {{business}}',
 E'Hello {{name}},\n\n{{business}} would like you to fill in your business details once, so we can add you as a customer.\n\nThe link works until {{days}} days after it was sent and can be used once.',
 'Fill in my details',
 '[{"name":"name","label":"Customer''s name","sample":"Anbu Pharmacy"},{"name":"business","label":"Business name","sample":"Sri Murugan Medicals"},{"name":"days","label":"Days the link works","sample":"7"}]'),
('PURCHASE_ORDER', 'Customers and suppliers', 'Purchase order', 'Sent to a supplier when an order is emailed.', 110, false,
 'Purchase order {{orderNo}}', 'Purchase order {{orderNo}}',
 E'Dear {{supplier}},\n\nPlease supply the following to {{deliverTo}}.\n\nPurchase order | {{orderNo}}\nDate | {{date}}\nNeeded by | {{neededBy}}\n\n{{items}}\n\nRates are expected rates before GST.\n\nNote | {{note}}\n\nThank you.\n{{business}}', null,
 '[{"name":"supplier","label":"Supplier","sample":"Kaveri Distributors"},{"name":"deliverTo","label":"Business and branch","sample":"Sri Murugan Medicals (Main branch)"},{"name":"business","label":"Business name","sample":"Sri Murugan Medicals"},{"name":"orderNo","label":"Order number","sample":"PO/26-27/000045","required":true},{"name":"date","label":"Order date","sample":"30-12-2026"},{"name":"neededBy","label":"Needed by (may be empty)","sample":"04-01-2027"},{"name":"items","label":"Medicines, quantities and rates","sample":"1. Paracetamol 500 mg - quantity 100, rate 12.50\n2. Cetirizine 10 mg - quantity 50, rate 8.20","required":true},{"name":"note","label":"Note on the order (may be empty)","sample":"Deliver before 11 am."}]'),
('STOCK_STATEMENT', 'Reports', 'Stock and sales statement', 'Sent to a company with the month''s CSV file.', 120, false,
 'Stock and sales statement for {{month}}', 'Stock and sales statement',
 E'Please find attached the stock and sales statement for {{month}} ({{count}} medicines).\n\nColumns: opening stock, purchase, purchase return, sales, sales return, free, other movements and closing stock, in units.', null,
 '[{"name":"month","label":"Month","sample":"2026-12"},{"name":"count","label":"Number of medicines","sample":"84"}]'),
('SCHEDULED_EXPORT', 'Reports', 'Scheduled export', 'Sent with a report file someone scheduled.', 130, false,
 '{{schedule}}', 'Your scheduled export',
 E'Your scheduled export "{{schedule}}" is attached.\n\nReport | {{report}}\nRows | {{rows}}\n\nSent automatically by Marunthagam.', null,
 '[{"name":"schedule","label":"Name of the schedule","sample":"Weekly sales register"},{"name":"report","label":"Report","sample":"Sales register"},{"name":"rows","label":"Number of rows","sample":"412"}]'),
('SETUP_CALL', 'Marunthagam to businesses', 'Set-up call booked', 'Tells an owner when we will call.', 140, true,
 'Your Marunthagam set-up call: {{when}}', 'Your set-up call',
 E'Hello,\n\n{{helper}} from Marunthagam will call you on {{when}} (India time), on the number ending {{lastDigits}}.\n\nNeed to cancel? Use the button below.\n\nMarunthagam',
 'See or cancel the call',
 '[{"name":"helper","label":"Who will call","sample":"Meena"},{"name":"when","label":"Day and time","sample":"Monday 4 January, 11:00 am","required":true},{"name":"lastDigits","label":"Last 4 digits of the number","sample":"4321"}]'),
('SETUP_REMINDER', 'Marunthagam to businesses', 'Set-up reminder', 'The frame around the messages sent from the onboarding pipeline.', 150, true,
 '{{subject}}', '{{subject}}', E'{{message}}', 'Continue',
 '[{"name":"subject","label":"Subject of the chosen message","sample":"Continue setting up Sri Murugan Medicals on Marunthagam","required":false},{"name":"message","label":"Text of the chosen message","sample":"Hello,\n\nYour set-up is waiting. Everything you entered is saved, so you can carry on from there.\n\nThe Marunthagam team","required":true}]'),
('LICENSE_KEY', 'Marunthagam to businesses', 'License key', 'Sends a new license key to its buyer.', 160, false,
 'Your Marunthagam license key', 'Your license key',
 E'Hello {{name}},\n\nHere is your Marunthagam license key.\n\n> {{licenseKey}}\n\nPlan | {{plan}}\nValid until | {{validUntil}}\n\nEnter it in Marunthagam under License. Keep this email: the key is not shown again.', null,
 '[{"name":"name","label":"Buyer''s name","sample":"Sri Murugan Medicals"},{"name":"licenseKey","label":"License key","sample":"MENO-XXXXX-XXXXX-XXXXX-XXXXX","required":true},{"name":"plan","label":"Plan","sample":"Retail Standard"},{"name":"validUntil","label":"Last valid day","sample":"2027-12-30"}]'),
('LICENSE_INVOICE', 'Marunthagam to businesses', 'License tax invoice', 'The tax invoice for a license. Keep every detail: it is a tax document.', 170, false,
 'Tax invoice {{invoiceNo}}', 'Tax invoice {{invoiceNo}}',
 E'Invoice number | {{invoiceNo}}\nDate | {{date}}\n\n**{{supplier}}**\n{{supplierAddress}}\nGSTIN {{supplierGstin}}\n\nBilled to\n**{{buyer}}**\n{{buyerAddress}}\n\nBuyer GSTIN | {{buyerGstin}}\nPlace of supply | {{placeOfSupply}}\nFor | {{description}}\nSAC | {{sac}}\nTaxable value | Rs {{taxable}}\nCGST | Rs {{cgst}}\nSGST/UTGST | Rs {{sgst}}\nIGST | Rs {{igst}}\nGST rate | {{gstRate}}%\nTotal | Rs {{total}}\nTax payable on reverse charge | No', null,
 '[{"name":"invoiceNo","label":"Invoice number","sample":"SW/26-27/000012","required":true},{"name":"date","label":"Invoice date","sample":"2026-12-30","required":true},{"name":"supplier","label":"Our legal name","sample":"Setups Works","required":true},{"name":"supplierAddress","label":"Our address","sample":"1 Example Street, Chennai 600001","required":true},{"name":"supplierGstin","label":"Our GSTIN","sample":"33AAAAA0000A1Z5","required":true},{"name":"buyer","label":"Buyer","sample":"Sri Murugan Medicals","required":true},{"name":"buyerAddress","label":"Buyer''s address","sample":"2 Example Street, Madurai 625001","required":true},{"name":"buyerGstin","label":"Buyer''s GSTIN (may be empty)","sample":"33BBBBB0000B1Z5","required":true},{"name":"placeOfSupply","label":"Place of supply","sample":"Tamil Nadu (33)","required":true},{"name":"description","label":"What was sold","sample":"Retail Standard, 12 months","required":true},{"name":"sac","label":"SAC","sample":"997331","required":true},{"name":"taxable","label":"Taxable value","sample":"10,000.00","required":true},{"name":"cgst","label":"CGST","sample":"900.00","required":true},{"name":"sgst","label":"SGST / UTGST","sample":"900.00","required":true},{"name":"igst","label":"IGST","sample":"0.00","required":true},{"name":"gstRate","label":"GST rate","sample":"18","required":true},{"name":"total","label":"Total","sample":"11,800.00","required":true}]');
