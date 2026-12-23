-- payment: cheque bounce (ACC-14). A customer's cheque comes back unpaid: the receipt is reversed (its invoices open again,
-- the voucher is mirrored), the bounce is recorded with the bank's reason, an optional bank charge is billed to the customer
-- (a debit voucher, off until a CA confirms the rule), and the customer is flagged once the bounces reach a limit.
-- A bounce record is immutable: it is never edited or deleted.
-- ⚠ Builder's choices (RESEARCHED_ANSWERS.md, confidence C): the reason list is the usual bank return reasons; GST on a bank
-- charge recovered from the customer is NOT worked out; the flag limit is a setting.
insert into lookup_option (list_code, code, label, sort_order) values
    ('cheque_bounce_reason', 'INSUFFICIENT_FUNDS', 'Funds insufficient', 1),
    ('cheque_bounce_reason', 'PAYMENT_STOPPED', 'Payment stopped by the drawer', 2),
    ('cheque_bounce_reason', 'ACCOUNT_CLOSED', 'Account closed', 3),
    ('cheque_bounce_reason', 'SIGNATURE_DIFFERS', 'Signature differs', 4),
    ('cheque_bounce_reason', 'STALE_OR_POST_DATED', 'Stale or post-dated', 5),
    ('cheque_bounce_reason', 'OTHER', 'Other reason', 6);

create table cheque_bounce (
    id             uuid          primary key,
    tenant_id      uuid          not null references tenant (id),
    branch_id      uuid          not null,
    receipt_id     uuid          not null,
    customer_id    uuid          not null,
    bounced_on     date          not null,
    reason_code    varchar(30)   not null,
    note           varchar(200),
    -- The bank charge billed to the customer; 0 when none. Posted as a voucher only while payment.bounce_charge_enabled is on.
    charge         numeric(18,4) not null default 0,
    created_at     timestamptz   not null,
    created_by     uuid          not null,
    updated_at     timestamptz   not null,
    updated_by     uuid,
    version        bigint        not null default 0,
    constraint fk_cheque_bounce_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint fk_cheque_bounce_receipt foreign key (receipt_id, tenant_id) references customer_receipt (id, tenant_id),
    constraint uq_cheque_bounce_receipt unique (tenant_id, receipt_id),
    constraint ck_cheque_bounce_reason check (reason_code ~ '^[A-Z_]{2,30}$'),
    constraint ck_cheque_bounce_note check (note is null or (length(btrim(note)) between 1 and 200 and note !~ '[[:cntrl:]]')),
    constraint ck_cheque_bounce_charge check (charge >= 0 and charge < 100000000)
);
create index ix_cheque_bounce_customer on cheque_bounce (tenant_id, customer_id, bounced_on desc, id desc);
create index ix_cheque_bounce_list on cheque_bounce (tenant_id, bounced_on desc, id desc);

create function cheque_bounce_guard() returns trigger language plpgsql as $$
begin
    raise exception 'a cheque bounce is never edited or deleted' using errcode = 'check_violation';
end $$;
create trigger trg_cheque_bounce_guard before update or delete on cheque_bounce
    for each row execute function cheque_bounce_guard();

alter table cheque_bounce enable row level security;
create policy tenant_isolation on cheque_bounce using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into setting_definition (key, value_type, list_code, default_value, min_value, max_value, sort_order,
                                label, help, group_code)
select k.key, k.type, null, k.dflt, k.lo, k.hi, (select coalesce(max(sort_order), 0) from setting_definition) + k.n,
       k.label, k.help, 'PARTIES'
  from (values
    ('payment.bounce_charge_enabled', 'BOOLEAN', 'false', null::integer, null::integer, 1, 'Bill the bank charge of a bounced cheque to the customer',
     'Lets you add the bank''s charge when a cheque bounces, as a debit to the customer. GST on the charge is not worked out here; off until your CA confirms the rule.'),
    ('payment.bounce_flag_after', 'INTEGER', '1', 1, 20, 2, 'Flag a customer after this many bounced cheques',
     'A customer with this many bounced cheques is marked on the receipts and bounce pages, so the counter can ask for cash.')
  ) as k(key, type, dflt, lo, hi, n, label, help);
