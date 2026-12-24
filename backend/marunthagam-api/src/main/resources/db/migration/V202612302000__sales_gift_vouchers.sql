-- Gift vouchers and flash sales (CRM-09, /crm/vouchers).
-- A voucher is money taken in advance: neither goods nor services (Circular 243/37/2024-GST), so no GST when it is sold; the bill it pays for
-- carries GST as usual. It works only within the company that sold it and is never paid out in cash once used (a closed system instrument,
-- RESEARCHED_ANSWERS R-17). The balance only moves by gift_voucher_entry rows.
create table gift_voucher (
    id           uuid          primary key,
    tenant_id    uuid          not null references tenant (id),
    company_id   uuid          not null,
    branch_id    uuid          not null,
    code         varchar(12)   not null,
    face_value   numeric(18,4) not null,
    balance      numeric(18,4) not null,
    sold_on      date          not null,
    expires_on   date          not null,
    party_id     uuid          references party (id),
    recipient    varchar(100),
    status       varchar(10)   not null default 'ACTIVE',
    created_at   timestamptz   not null,
    created_by   uuid,
    updated_at   timestamptz   not null,
    updated_by   uuid,
    version      bigint        not null default 0,
    constraint uq_gift_voucher_id_tenant unique (id, tenant_id),
    constraint uq_gift_voucher_code unique (tenant_id, code),
    constraint fk_gift_voucher_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint ck_gift_voucher_code check (code ~ '^[A-HJ-NP-Z2-9]{12}$'),
    constraint ck_gift_voucher_value check (face_value > 0 and balance >= 0 and balance <= face_value),
    constraint ck_gift_voucher_dates check (expires_on >= sold_on),
    constraint ck_gift_voucher_recipient check (recipient is null or (recipient = btrim(recipient) and char_length(recipient) >= 1 and recipient !~ '[[:cntrl:]]')),
    constraint ck_gift_voucher_status check (status in ('ACTIVE', 'CANCELLED', 'CLOSED') and (status = 'ACTIVE' or balance = 0))
);
create index ix_gift_voucher_list on gift_voucher (tenant_id, branch_id, sold_on desc);
alter table gift_voucher enable row level security;
create policy tenant_isolation on gift_voucher using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- Every movement: SALE brings the balance in; REDEEM pays a bill; REFUND gives the money back for an unused voucher; EXPIRE moves an expired
-- balance to income. Never changed.
create table gift_voucher_entry (
    id            uuid          primary key,
    tenant_id     uuid          not null references tenant (id),
    branch_id     uuid          not null,
    voucher_id    uuid          not null,
    kind          varchar(10)   not null,
    amount        numeric(18,4) not null,
    balance_after numeric(18,4) not null,
    entry_date    date          not null,
    tender        varchar(10),
    reference     varchar(40),
    invoice_id    uuid,
    note          varchar(200),
    created_at    timestamptz   not null,
    created_by    uuid,
    constraint fk_gift_voucher_entry_voucher foreign key (voucher_id, tenant_id) references gift_voucher (id, tenant_id),
    constraint fk_gift_voucher_entry_invoice foreign key (invoice_id, tenant_id, branch_id) references sales_invoice (id, tenant_id, branch_id),
    constraint ck_gift_voucher_entry_kind check (kind in ('SALE', 'REDEEM', 'REFUND', 'EXPIRE')),
    constraint ck_gift_voucher_entry_amount check (amount > 0 and balance_after >= 0),
    constraint ck_gift_voucher_entry_tender check ((kind in ('SALE', 'REFUND')) = (tender is not null)
        and (tender is null or tender in ('CASH', 'UPI', 'CARD', 'WALLET'))),
    constraint ck_gift_voucher_entry_invoice check ((kind = 'REDEEM') = (invoice_id is not null))
);
create index ix_gift_voucher_entry_voucher on gift_voucher_entry (tenant_id, voucher_id, created_at);
create index ix_gift_voucher_entry_shift on gift_voucher_entry (tenant_id, branch_id, created_at) where tender = 'CASH';
alter table gift_voucher_entry enable row level security;
create policy tenant_isolation on gift_voucher_entry using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- Paying a bill with a voucher.
alter table sales_payment drop constraint ck_sales_payment_tender,
    add constraint ck_sales_payment_tender check (tender in ('CASH', 'UPI', 'CARD', 'WALLET', 'CREDIT', 'VOUCHER'));
insert into lookup_option (list_code, code, label, sort_order) values ('pos_tender', 'VOUCHER', 'Gift voucher', 6);

-- Cash taken for vouchers less cash given back, inside expected_cash.
alter table cash_shift add column voucher_cash numeric(18,4) not null default 0;

insert into system_ledger (system_code, name, kind, sort_order, group_code) values
    ('GIFT_VOUCHERS', 'Gift vouchers outstanding', 'LIABILITY', 63, 'CURRENT_LIABILITIES'),
    ('VOUCHERS_EXPIRED', 'Expired gift vouchers', 'INCOME', 64, 'INDIRECT_INCOMES');
insert into posting_event (event_code, label, note, sort_order) values
    ('GIFT_VOUCHER', 'Gift voucher', 'Selling a voucher is not a sale: the money is owed until a bill uses it or it expires.', 12);
insert into posting_role (event_code, role_code, label, allowed_kinds, sort_order) values
    ('GIFT_VOUCHER', 'OUTSTANDING', 'Vouchers sold and not used', 'LIABILITY', 1),
    ('GIFT_VOUCHER', 'EXPIRED', 'Expired balance taken as income', 'INCOME', 2),
    ('GIFT_VOUCHER', 'CASH', 'Cash received', 'ASSET', 3),
    ('GIFT_VOUCHER', 'CLEARING', 'Card, UPI and wallet received', 'ASSET', 4);
insert into system_posting_rule (event_code, role_code, ledger_system_code, effective_from) values
    ('GIFT_VOUCHER', 'OUTSTANDING', 'GIFT_VOUCHERS', date '2000-01-01'),
    ('GIFT_VOUCHER', 'EXPIRED', 'VOUCHERS_EXPIRED', date '2000-01-01'),
    ('GIFT_VOUCHER', 'CASH', 'CASH', date '2000-01-01'),
    ('GIFT_VOUCHER', 'CLEARING', 'CARD_UPI_CLEARING', date '2000-01-01');

insert into setting_definition (key, value_type, list_code, default_value, min_value, max_value, sort_order, label, help, group_code, pattern) values
    ('voucher.valid_months', 'INTEGER', null, '12', 1, 120, 40,
     'Gift vouchers are valid for (months)', 'The last day offered when a voucher is sold. It can be changed on each voucher. A very short time may be called unfair to the customer.', 'BILLING', null),
    ('voucher.max_value', 'INTEGER', null, '10000', 1, 1000000, 41,
     'Highest gift voucher value (rupees)', 'The most one voucher can be sold for.', 'BILLING', null);

insert into permission (code, description) values
    ('sales.voucher.view', 'See gift vouchers and what is left on them'),
    ('sales.voucher.manage', 'Sell, extend, refund and close gift vouchers, and see their codes');
insert into role_permission (role, permission_code) values
    ('OWNER', 'sales.voucher.view'), ('OWNER', 'sales.voucher.manage'),
    ('BRANCH_MANAGER', 'sales.voucher.view'), ('BRANCH_MANAGER', 'sales.voucher.manage');

-- Flash sales: a kind of offer with its own price for each medicine, from one moment (valid_from + from_time) to another (valid_to + to_time, not included).
alter table offer drop constraint ck_offer_kind, drop constraint ck_offer_benefit, drop constraint ck_offer_hours,
    add constraint ck_offer_kind check (kind in ('BILL', 'ITEM', 'BUY_GET', 'COMBO', 'FLASH')),
    add constraint ck_offer_benefit check (case when kind = 'FLASH' then benefit = 'PRICE' and benefit_value = 0
        else benefit in ('PERCENT', 'AMOUNT') and benefit_value > 0 and (benefit <> 'PERCENT' or benefit_value <= 100) and (kind <> 'BUY_GET' or benefit = 'PERCENT') end),
    add constraint ck_offer_hours check (case when kind = 'FLASH'
        then from_time is not null and to_time is not null and valid_to is not null and valid_from + from_time < valid_to + to_time
        else (from_time is null) = (to_time is null) and (from_time is null or from_time < to_time) end);
alter table offer_target add column price numeric(18,4),
    add constraint ck_offer_target_price check (price is null or (price > 0 and item_id is not null and not is_reward));
