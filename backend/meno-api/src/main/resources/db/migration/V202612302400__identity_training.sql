-- Staff training (ADM-13, /help/training): lessons, their questions, each person's attempts and certificates.
-- Lessons are MENO's own text, the same for every business. A lesson is meant for whoever holds its permission (none: everyone), so it follows the person's
-- roles, own roles included, without naming one. Raise "version" in a later migration when a lesson changes: people are then asked to take it again.
create table training_lesson (
    code             varchar(40)   primary key,
    sort_order       integer       not null unique,
    title            varchar(120)  not null,
    summary          varchar(200)  not null,
    minutes          integer       not null,
    permission_code  varchar(100)  references permission (code),
    route            varchar(120)  not null,
    steps            text[]        not null,
    version          integer       not null default 1,
    active           boolean       not null default true,
    constraint ck_training_lesson_code check (code ~ '^[A-Z][A-Z0-9_]{1,39}$'),
    constraint ck_training_lesson_minutes check (minutes between 1 and 60),
    constraint ck_training_lesson_route check (route ~ '^/[a-z0-9/-]*$'),
    constraint ck_training_lesson_steps check (cardinality(steps) >= 1),
    constraint ck_training_lesson_version check (version >= 1)
);
create table training_question (
    lesson_code  varchar(40)   not null references training_lesson (code),
    question_no  integer       not null,
    question     varchar(300)  not null,
    options      text[]        not null,
    answer       integer       not null,
    explanation  varchar(300)  not null,
    primary key (lesson_code, question_no),
    constraint ck_training_question_no check (question_no >= 1),
    constraint ck_training_question_answer check (cardinality(options) between 2 and 6 and answer between 1 and cardinality(options))
);
create table training_attempt (
    id              uuid         primary key,
    tenant_id       uuid         not null references tenant (id),
    user_id         uuid         not null references app_user (id) on delete cascade,
    lesson_code     varchar(40)  not null references training_lesson (code),
    lesson_version  integer      not null,
    answers         integer[]    not null,
    score           integer      not null,
    total           integer      not null,
    passed          boolean      not null,
    created_at      timestamptz  not null,
    constraint ck_training_attempt_score check (total >= 1 and score between 0 and total and cardinality(answers) = total)
);
create index ix_training_attempt_user on training_attempt (tenant_id, user_id, lesson_code, created_at desc);
create table training_certificate (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    user_id         uuid          not null references app_user (id) on delete cascade,
    certificate_no  varchar(20)   not null,
    person_name     varchar(200)  not null,
    business_name   varchar(200)  not null,
    lessons         text[]        not null,
    lesson_keys     text[]        not null,
    issued_at       timestamptz   not null,
    constraint uq_training_certificate_no unique (tenant_id, certificate_no),
    constraint ck_training_certificate_lessons check (cardinality(lessons) >= 1 and cardinality(lessons) = cardinality(lesson_keys))
);
create index ix_training_certificate_user on training_certificate (tenant_id, user_id, issued_at desc);

alter table training_attempt enable row level security;
create policy tenant_isolation on training_attempt using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table training_certificate enable row level security;
create policy tenant_isolation on training_certificate using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into training_lesson (code, sort_order, title, summary, minutes, permission_code, route, steps) values
    ('GETTING_STARTED', 10, 'Finding your way around MENO', 'Sign-in, branch, search and keys.', 4, null, '/dashboard', array['Sign in with your own email or mobile number. What you see depends on the permissions the owner gave you, so your menu can be shorter than a colleague''s.', 'If you work at more than one branch, check the branch before you start. Bills and stock belong to the branch you chose. Switch it from your name at the foot of the menu.', 'Press Ctrl+K to search for a page, a medicine, a customer or a bill.', 'Press Ctrl+/ to see the keys that work on the page you are on. Counter billing can be done without a mouse.', 'You can read the screens in another language: open the menu under your name and choose it. Printed bills stay in English.']),
    ('SAFE_USE', 20, 'Keeping accounts and patient details safe', 'Passwords, shared computers and health information.', 4, null, '/dashboard', array['Use only your own account. Every bill, change and approval is recorded with the name of the person signed in.', 'Never tell anyone your password or a code sent to your phone, even someone who says they are from MENO.', 'Sign out when you leave a shared computer. If a phone or computer is lost, choose ''Sign out of all devices'' and tell the owner.', 'What a person buys and what a doctor prescribed is private. Look it up only to serve that person, and don''t read it aloud at the counter.', 'Don''t send patient lists or prescription photos through your personal WhatsApp or email.']),
    ('COUNTER_BILLING', 30, 'Billing at the counter', 'From the first medicine to the printed bill.', 6, 'sales.bill.create', '/sales/pos', array['Press F2 and scan the barcode, or type part of the medicine or salt name. MENO picks the batch that expires first.', 'Check the strip in your hand against the bill: name, strength, batch and expiry.', 'Press F3 to add the customer. Their name on the bill makes returns and repeat purchases easier.', 'Press F8 for a discount. If it is more than you may give, a manager has to approve it.', 'Press F9 for payment, choose how the customer pays, and check the change to give.', 'Press F10 to save and print. If the customer steps away, press F6 to hold the bill and F7 to bring it back.', 'A medicine is never sold above the MRP on its pack, and an expired batch can''t be billed.']),
    ('PRESCRIPTIONS', 40, 'Selling prescription medicines', 'Schedule H, H1 and X at the counter.', 6, 'compliance.prescription.view', '/compliance/prescriptions', array['Schedule H, H1 and X medicines are sold only on a doctor''s prescription. MENO asks for it before the bill can be saved.', 'Read the prescription yourself: patient, medicine, strength, dose, date and the doctor''s name and registration.', 'Press F4 on the bill to add the doctor and the prescription.', 'A Schedule H1 sale goes into a separate register: the prescriber''s name and address, the patient''s name, the medicine and the quantity. MENO fills it from the bill, so enter these details correctly. The register is kept for three years.', 'If anything on the prescription is unclear, ask the pharmacist. Don''t guess a name or a strength.', 'Offer a substitute only when the pharmacist agrees.']),
    ('COUNTER_CLOSING', 50, 'Opening and closing the cash counter', 'Count, compare and explain.', 4, 'sales.shift.manage', '/sales/counter-closing', array['Open the shift with the cash that is really in the drawer. That amount is the float.', 'Take payment in the way it was entered on the bill. Cash entered as UPI makes both totals wrong.', 'At the end, count the notes and coins before you look at the expected amount.', 'If the count and the expected cash differ, write what happened. Never add or take money to make it match.', 'Give the cash to the person responsible, and keep the float for the next shift.']),
    ('RETURNS', 60, 'Taking back medicines', 'Returns, checks and credit notes.', 5, 'returns.sales.manage', '/sales/returns', array['Find the bill first. A return is made against it, so the price, GST and batch come from the bill.', 'Check the strip: same batch as the bill, unopened, not damaged, not expired, and kept as the pack says.', 'Choose honestly whether it can be sold again. A medicine in doubt is not put back on the shelf.', 'MENO makes a credit note. The bill itself is never edited or deleted.', 'Give the money back, or keep it as credit, as your shop''s policy says.']),
    ('BATCHES_AND_EXPIRY', 70, 'Batches, expiry and stock', 'Keep the shelf and the screen the same.', 5, 'inventory.stock.view', '/inventory/expiry', array['Every medicine is kept by batch. A batch has its own expiry, MRP and cost.', 'Put the batch that expires first in front, so the shelf follows the same order as the bill.', 'Look at the expiry list often. A near-expiry batch can go back to the supplier, or to a branch that will sell it in time.', 'Keep expired and damaged packs apart from stock for sale, with a clear label.', 'Stock changes only through a purchase, sale, return, transfer or adjustment. If the shelf and the screen differ, tell the person who does adjustments. Don''t fix it with a false bill.']),
    ('STOCK_COUNT', 80, 'Counting stock', 'A count you can trust.', 4, 'inventory.count.manage', '/inventory/audit', array['Count one rack or one group at a time, and finish it before you start another.', 'Count what is on the shelf before you look at the number on the screen.', 'Check the batch number and expiry on each pack. The right quantity in the wrong batch is still an error.', 'Count loose strips and tablets too.', 'Count again where the difference is large. Then write the reason and send it for approval.']),
    ('PURCHASE_ENTRY', 90, 'Receiving goods and entering purchase bills', 'Check the box, then the bill.', 6, 'purchase.invoice.create', '/purchase/invoices', array['Check the delivery against the supplier''s bill before anyone signs: medicines, quantities, free packs and damage.', 'Enter each batch from the pack, not from memory: batch number, expiry and MRP.', 'Enter free quantity as free, not as part of the billed quantity. The cost per strip depends on it.', 'Look at a rate or MRP that MENO marks as changed. Ask the supplier when it looks wrong.', 'Compare the total with the supplier''s bill before you post. A posted purchase can''t be edited; it can only be reversed.', 'Refuse a pack with a short expiry, or agree on a return first.']),
    ('CUSTOMER_CREDIT', 100, 'Selling on credit', 'Limits, due dates and collections.', 5, 'party.outstanding.view', '/reports/outstanding', array['A credit limit is the most a customer may owe. Credit days are how long they have to pay.', 'Look at what is overdue before you take a large order, not after.', 'Going over a limit needs an approval. Ask before you promise the goods.', 'Record a payment the day it comes, against the bills it pays.', 'A cheque is not money until the bank clears it.']),
    ('BOOKS_AND_GST', 110, 'Books and GST each month', 'Clean books before the return.', 6, 'accounting.books.view', '/finance/day-book', array['Sales, purchases, payments and returns post to the books by themselves. Use a journal only for what no other page covers.', 'Check the cash and bank books against the drawer and the bank statement.', 'Compare your purchases with GSTR-2B before you claim input credit.', 'MENO prepares the figures for GSTR-1 and GSTR-3B. You check them and file them on the GST portal yourself.', 'Correct a mistake with a reversal or a credit or debit note. Then lock the period, so nothing changes after filing.']),
    ('PEOPLE_AND_ACCESS', 120, 'Managing people and access', 'For those who add staff.', 5, 'identity.user.manage', '/admin/users', array['Give each person their own account and only the permissions their work needs.', 'Limit people to the branches where they work.', 'Deactivate an account on the day a person leaves. Their old bills keep their name.', 'Look at the audit logs and the approvals from time to time, and ask about what you don''t understand.', 'See on this page who has finished their lessons, and give new staff time to do them.']);

insert into training_question (lesson_code, question_no, question, options, answer, explanation) values
    ('GETTING_STARTED', 1, 'A page your colleague uses isn''t in your menu. What is the likely reason?', array['The page is broken', 'You don''t have the permission for it', 'You must sign out of all devices'], 2, 'The menu shows only what your permissions allow. The owner can change them.'),
    ('GETTING_STARTED', 2, 'You work at two branches. What do you check before billing?', array['The branch that is chosen', 'The colour of the screen', 'The language'], 1, 'Stock and bill numbers belong to the chosen branch.'),
    ('GETTING_STARTED', 3, 'Which keys open search from any page?', array['Ctrl+K', 'Ctrl+P', 'Alt+F4'], 1, 'Ctrl+K searches pages, medicines, customers and bills.'),
    ('SAFE_USE', 1, 'A colleague forgot their password and wants to bill on your account. What do you do?', array['Let them, it is quicker', 'Ask them to reset their own password', 'Write your password on a note'], 2, 'Bills carry the name of the account. Each person uses their own.'),
    ('SAFE_USE', 2, 'Someone phones, says they are from support and asks for the code on your phone. What do you do?', array['Read it out', 'Send it by message', 'Refuse and tell the owner'], 3, 'Nobody needs that code but you.'),
    ('SAFE_USE', 3, 'A neighbour asks which medicines another customer takes. What do you say?', array['You can''t share that', 'The names, but not the doses', 'The full list'], 1, 'What a person buys is private.'),
    ('COUNTER_BILLING', 1, 'Which batch does MENO choose first?', array['The newest one', 'The one that expires first', 'The cheapest one'], 2, 'First expiry, first out keeps stock from expiring on the shelf.'),
    ('COUNTER_BILLING', 2, 'The customer forgot their purse and will be back in ten minutes. What do you do?', array['Hold the bill with F6', 'Save it and hope', 'Delete the medicines one by one'], 1, 'A held bill comes back with F7.'),
    ('COUNTER_BILLING', 3, 'The pack shows MRP 50. What is the most you can charge for it?', array['55, with service', 'Whatever the customer accepts', '50'], 3, 'The MRP includes GST and is the highest price allowed.'),
    ('COUNTER_BILLING', 4, 'Your discount is refused as too high. What now?', array['Ask a manager to approve it', 'Raise the price first, then give the discount', 'Bill on a colleague''s account'], 1, 'The approval is recorded with the manager''s name.'),
    ('PRESCRIPTIONS', 1, 'A customer wants a Schedule H1 antibiotic and has no prescription. What do you do?', array['Sell one strip only', 'Don''t sell it without a prescription', 'Sell it and add a doctor''s name later'], 2, 'The law allows it only on a prescription.'),
    ('PRESCRIPTIONS', 2, 'Which sales go into the H1 register?', array['Every Schedule H1 sale', 'Only sales above 500 rupees', 'Only sales to new customers'], 1, 'Each supply is recorded when it is made.'),
    ('PRESCRIPTIONS', 3, 'You can''t read the strength on the prescription. What do you do?', array['Choose the most common one', 'Choose the lowest one', 'Ask the pharmacist'], 3, 'A guess can harm the patient.'),
    ('PRESCRIPTIONS', 4, 'How long is the H1 register kept?', array['Three months', 'Three years', 'Until the page is full'], 2, 'The Drugs Rules ask for three years.'),
    ('COUNTER_CLOSING', 1, 'The drawer has 40 rupees less than expected. What do you do?', array['Add 40 rupees from your pocket', 'Enter the real count and write a note', 'Enter the expected amount'], 2, 'A small honest difference can be found. A hidden one can''t.'),
    ('COUNTER_CLOSING', 2, 'What is the float?', array['The cash in the drawer when the shift opens', 'The day''s sales', 'The card payments'], 1, 'It is counted again at closing.'),
    ('COUNTER_CLOSING', 3, 'When do you count the cash?', array['After seeing the expected amount', 'Before looking at the expected amount', 'Only when the owner asks'], 2, 'Counting first keeps the count honest.'),
    ('RETURNS', 1, 'The batch on the strip isn''t the batch on the bill. What do you do?', array['Accept it, the medicine is the same', 'Don''t accept it against that bill', 'Change the bill'], 2, 'It may not have been sold by your shop.'),
    ('RETURNS', 2, 'An insulin pen comes back warm. Can it go back on the shelf?', array['No', 'Yes, after cooling it', 'Yes, at a discount'], 1, 'Nobody can tell whether it still works.'),
    ('RETURNS', 3, 'What happens to the first bill?', array['It is deleted', 'It is edited', 'It stays, and a credit note is added'], 3, 'Saved bills never change.'),
    ('BATCHES_AND_EXPIRY', 1, 'Two batches of one medicine are on the shelf. Which goes in front?', array['The one with more strips', 'The one that expires first', 'The one that came last'], 2, 'It should be sold first.'),
    ('BATCHES_AND_EXPIRY', 2, 'Where do expired packs go?', array['Apart from stock for sale, labelled', 'Behind the other packs', 'In the staff drawer'], 1, 'They must not be sold by mistake.'),
    ('BATCHES_AND_EXPIRY', 3, 'The screen shows 12 strips and the shelf has 10. What do you do?', array['Make a bill for two strips', 'Ignore it', 'Report it so that an adjustment is made'], 3, 'An adjustment records the reason and who approved it.'),
    ('STOCK_COUNT', 1, 'What do you count first?', array['The screen''s number', 'What is on the shelf', 'The purchase bills'], 2, 'The screen''s number can mislead you.'),
    ('STOCK_COUNT', 2, 'The total is right but the batches are mixed up. Is the count right?', array['Yes', 'Only for costly medicines', 'No'], 3, 'Expiry and recalls work by batch.'),
    ('STOCK_COUNT', 3, 'A medicine is 50 strips short. What comes next?', array['Count it again', 'Post it at once', 'Leave it out'], 1, 'Most large differences are counting mistakes.'),
    ('PURCHASE_ENTRY', 1, 'The supplier billed 10 strips and gave 1 free. How do you enter it?', array['11 billed', '10 billed and 1 free', '10 billed, and keep the free one'], 2, 'Stock goes up by 11 and the cost is spread over them.'),
    ('PURCHASE_ENTRY', 2, 'Where does the expiry date come from?', array['The pack', 'Last month''s purchase', 'A guess of two years'], 1, 'A wrong expiry lets an expired medicine be sold.'),
    ('PURCHASE_ENTRY', 3, 'You find a mistake after posting. What do you do?', array['Edit the purchase', 'Reverse it and enter it again', 'Change the stock by hand'], 2, 'Posted documents don''t change, so the books stay right.'),
    ('CUSTOMER_CREDIT', 1, 'A customer is over the limit and wants more goods. What do you do?', array['Ask for approval before you promise', 'Split the order into two bills', 'Bill it to another customer'], 1, 'The person who approves sees what is owed.'),
    ('CUSTOMER_CREDIT', 2, 'When do you record a payment?', array['At the end of the month', 'The day it comes', 'When the customer asks'], 2, 'Late entries make good customers look overdue.'),
    ('CUSTOMER_CREDIT', 3, 'A cheque for the full amount arrives today. Is the debt settled?', array['Yes', 'Only if it is a large cheque', 'Not until it clears'], 3, 'It can still bounce.'),
    ('BOOKS_AND_GST', 1, 'Does MENO file the GST return for you?', array['No, it prepares the figures and you file them', 'Yes, every month', 'Only GSTR-1'], 1, 'Filing is done on the GST portal by you or your accountant.'),
    ('BOOKS_AND_GST', 2, 'What do you compare with GSTR-2B?', array['Sales', 'Salaries', 'Purchases'], 3, 'Input credit needs the supplier''s invoice to appear there.'),
    ('BOOKS_AND_GST', 3, 'Why lock a period after filing?', array['To save space', 'So that the books keep matching the return', 'To hide old bills'], 2, 'A late change would make the books and the return differ.'),
    ('PEOPLE_AND_ACCESS', 1, 'Three people share the counter. How many accounts do you make?', array['One, called Counter', 'One for each person', 'Two'], 2, 'A shared account hides who did what.'),
    ('PEOPLE_AND_ACCESS', 2, 'A cashier left yesterday. What do you do with the account?', array['Deactivate it', 'Give it to the next cashier', 'Leave it'], 1, 'The history stays and nobody can sign in with it.'),
    ('PEOPLE_AND_ACCESS', 3, 'How many permissions should a new cashier get?', array['All of them, to be safe', 'The same as the owner', 'Only what the work needs'], 3, 'More can be added at any time.');
