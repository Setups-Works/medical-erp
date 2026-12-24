-- accounting: posting rules (ACX-17). Which system ledger each part of a document's voucher lands in, by system code, effective-dated. The platform's
-- defaults (system_posting_rule, the same for every business) reproduce what the posting engine did before this table existed; a business adds its own
-- rule (posting_rule) from a date on, and a voucher is posted with the rule in force on the document's date. Vouchers already posted never change.
-- Posting is refused (422 ACCOUNTING_POSTING_RULE_MISSING) when no rule applies. ⚠ The default mapping is a starting template; a CA confirms it
-- (RESEARCHED_ANSWERS.md, confidence C).
create table posting_event (
    event_code  varchar(30)  primary key,
    label       varchar(80)  not null,
    note        varchar(300),
    sort_order  integer      not null,
    constraint ck_posting_event_code check (event_code ~ '^[A-Z][A-Z_]{0,29}$')
);
create table posting_role (
    event_code    varchar(30)  not null references posting_event (event_code),
    role_code     varchar(30)  not null,
    label         varchar(80)  not null,
    allowed_kinds varchar(100) not null,
    sort_order    integer      not null,
    primary key (event_code, role_code),
    constraint ck_posting_role_code check (role_code ~ '^[A-Z][A-Z_]{0,29}$')
);
create table system_posting_rule (
    event_code         varchar(30) not null,
    role_code          varchar(30) not null,
    ledger_system_code varchar(30) not null references system_ledger (system_code),
    effective_from     date        not null,
    primary key (event_code, role_code, effective_from),
    foreign key (event_code, role_code) references posting_role (event_code, role_code)
);

insert into posting_event (event_code, label, note, sort_order) values
    ('SALE', 'Sale', null, 1),
    ('SALES_RETURN', 'Sales return (credit note)', null, 2),
    ('PURCHASE', 'Purchase', null, 3),
    ('PURCHASE_RETURN', 'Purchase return (debit note)', null, 4),
    ('RECEIPT', 'Customer receipt', 'Debits the cash or bank ledger of the payment mode (set on the payment mode in Settings) and credits the customer''s own ledger. No ledger is chosen here.', 5),
    ('PAYMENT', 'Supplier payment', 'Debits the supplier''s own ledger and credits the cash or bank ledger of the payment mode (set on the payment mode in Settings). No ledger is chosen here.', 6),
    ('INTEREST_NOTE', 'Interest note', null, 7),
    ('EXPENSE', 'Expense or income entry', 'You choose the expense or income ledger and the cash or bank ledger on each entry. No ledger is fixed here.', 8),
    ('WRITE_OFF', 'Write-off', 'There is no write-off document yet, so nothing posts and no rule is needed.', 9);

insert into posting_role (event_code, role_code, label, allowed_kinds, sort_order) values
    ('SALE', 'SALES', 'Sales (taxable value)', 'INCOME', 1),
    ('SALE', 'INVOICE_CHARGES', 'Charges recovered', 'INCOME', 2),
    ('SALE', 'OUTPUT_CGST', 'Output CGST', 'LIABILITY', 3),
    ('SALE', 'OUTPUT_SGST', 'Output SGST', 'LIABILITY', 4),
    ('SALE', 'OUTPUT_IGST', 'Output IGST', 'LIABILITY', 5),
    ('SALE', 'OUTPUT_CESS', 'Output cess', 'LIABILITY', 6),
    ('SALE', 'TCS_PAYABLE', 'TCS collected', 'LIABILITY', 7),
    ('SALE', 'TDS_PAYABLE', 'TDS deducted', 'LIABILITY', 8),
    ('SALE', 'ROUND_OFF', 'Round off', 'EXPENSE,INCOME', 9),
    ('SALE', 'CASH', 'Cash received', 'ASSET', 10),
    ('SALE', 'CLEARING', 'Card, UPI and wallet received', 'ASSET', 11),
    ('SALES_RETURN', 'SALES_RETURN', 'Sales returned (taxable value)', 'INCOME,EXPENSE', 1),
    ('SALES_RETURN', 'OUTPUT_CGST', 'Output CGST reversed', 'LIABILITY', 2),
    ('SALES_RETURN', 'OUTPUT_SGST', 'Output SGST reversed', 'LIABILITY', 3),
    ('SALES_RETURN', 'OUTPUT_IGST', 'Output IGST reversed', 'LIABILITY', 4),
    ('SALES_RETURN', 'OUTPUT_CESS', 'Output cess reversed', 'LIABILITY', 5),
    ('SALES_RETURN', 'ROUND_OFF', 'Round off', 'EXPENSE,INCOME', 6),
    ('PURCHASE', 'PURCHASE', 'Purchase (taxable value)', 'EXPENSE', 1),
    ('PURCHASE', 'FREIGHT_INWARD', 'Charges paid', 'EXPENSE', 2),
    ('PURCHASE', 'INPUT_CGST', 'Input CGST', 'ASSET', 3),
    ('PURCHASE', 'INPUT_SGST', 'Input SGST', 'ASSET', 4),
    ('PURCHASE', 'INPUT_IGST', 'Input IGST', 'ASSET', 5),
    ('PURCHASE', 'ROUND_OFF', 'Round off', 'EXPENSE,INCOME', 6),
    ('PURCHASE_RETURN', 'PURCHASE_RETURN', 'Purchase returned (taxable value)', 'EXPENSE,INCOME', 1),
    ('PURCHASE_RETURN', 'INPUT_CGST', 'Input CGST reversed', 'ASSET', 2),
    ('PURCHASE_RETURN', 'INPUT_SGST', 'Input SGST reversed', 'ASSET', 3),
    ('PURCHASE_RETURN', 'INPUT_IGST', 'Input IGST reversed', 'ASSET', 4),
    ('PURCHASE_RETURN', 'ROUND_OFF', 'Round off', 'EXPENSE,INCOME', 5),
    ('INTEREST_NOTE', 'INCOME', 'Interest income', 'INCOME', 1);

insert into system_posting_rule (event_code, role_code, ledger_system_code, effective_from)
select r.event_code, r.role_code,
       case when r.role_code in ('CASH') then 'CASH'
            when r.role_code = 'CLEARING' then 'CARD_UPI_CLEARING'
            when r.role_code = 'INCOME' then 'INTEREST_RECEIVED'
            else r.role_code end,
       date '2000-01-01'
  from posting_role r;

create table posting_rule (
    id                 uuid        primary key,
    tenant_id          uuid        not null references tenant (id),
    event_code         varchar(30) not null,
    role_code          varchar(30) not null,
    ledger_system_code varchar(30) not null references system_ledger (system_code),
    effective_from     date        not null,
    created_at         timestamptz not null,
    created_by         uuid,
    updated_at         timestamptz not null,
    updated_by         uuid,
    version            bigint      not null default 0,
    foreign key (event_code, role_code) references posting_role (event_code, role_code),
    constraint uq_posting_rule unique (tenant_id, event_code, role_code, effective_from)
);
create index ix_posting_rule_lookup on posting_rule (tenant_id, event_code, role_code, effective_from desc);
alter table posting_rule enable row level security;
create policy tenant_isolation on posting_rule using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('accounting.posting.view', 'See which ledgers each document posts to'),
    ('accounting.posting.manage', 'Change which ledger a document posts to, from a date');
insert into role_permission (role, permission_code) values
    ('OWNER', 'accounting.posting.view'), ('OWNER', 'accounting.posting.manage'),
    ('ACCOUNTANT', 'accounting.posting.view'), ('ACCOUNTANT', 'accounting.posting.manage');
