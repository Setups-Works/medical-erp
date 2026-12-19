-- accounting: documents that settle or charge a party outside a sale or purchase (PTY-25, PTY-29).
--   CONTRA         a business that is both customer and supplier: what they owe us is set against what we owe them.
--                  Dr supplier ledger, Cr customer ledger, same amount (R-35).
--   INTEREST_NOTE  interest on overdue invoices charged to a customer. Dr customer ledger, Cr Interest Income.
-- Both post a voucher in the same transaction and are never edited: a reversal posts the mirror voucher. Both are
-- OFF until their tenant setting is switched on (rules not confirmed by a CA: R-35 confidence C, R-06 GST on interest).
-- ⚠ Prakalya / the CA to confirm: GST on interest is NOT worked out here, the note carries interest only.

insert into lookup_option (list_code, code, label, sort_order) values
    ('document_type', 'CNT', 'Contra voucher', 13),
    ('document_type', 'INN', 'Interest debit note', 14);

insert into system_ledger (system_code, name, kind, sort_order) values ('INTEREST_INCOME', 'Interest Income', 'INCOME', 7);

create table party_adjustment (
    id               uuid          primary key,
    tenant_id        uuid          not null references tenant (id),
    branch_id        uuid          not null,
    fy_id            uuid          not null,
    kind             varchar(20)   not null,
    doc_no           varchar(40)   not null,
    doc_date         date          not null,
    customer_id      uuid          not null,
    -- Only a contra has a supplier: the same business in its other role.
    supplier_id      uuid,
    amount           numeric(18,4) not null,
    -- An interest note keeps what it was worked out from, so the document never changes.
    interest_as_of   date,
    interest_pct     numeric(7,4),
    interest_basis   varchar(50),
    lines            jsonb,
    narration        varchar(200),
    status           varchar(10)   not null default 'POSTED',
    reversed_at      timestamptz,
    reversed_by      uuid,
    reversal_reason  varchar(200),
    idempotency_key  varchar(64),
    request_hash     varchar(64),
    created_at       timestamptz   not null,
    created_by       uuid          not null,
    updated_at       timestamptz   not null,
    updated_by       uuid,
    version          bigint        not null default 0,
    constraint fk_party_adjustment_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint fk_party_adjustment_fy foreign key (fy_id, tenant_id) references financial_year (id, tenant_id),
    constraint fk_party_adjustment_customer foreign key (customer_id, tenant_id) references party (id, tenant_id),
    constraint fk_party_adjustment_supplier foreign key (supplier_id, tenant_id) references party (id, tenant_id),
    constraint ck_party_adjustment_kind check (kind in ('CONTRA', 'INTEREST_NOTE')),
    constraint ck_party_adjustment_status check (status in ('POSTED', 'REVERSED')),
    constraint ck_party_adjustment_doc_no check (length(btrim(doc_no)) between 1 and 40),
    constraint ck_party_adjustment_amount check (amount > 0 and amount < 100000000000000),
    constraint ck_party_adjustment_shape check (
        (kind = 'CONTRA' and supplier_id is not null and supplier_id <> customer_id and interest_as_of is null
            and interest_pct is null and interest_basis is null and lines is null)
        or (kind = 'INTEREST_NOTE' and supplier_id is null and interest_as_of is not null and interest_pct is not null
            and interest_basis is not null and lines is not null)),
    constraint ck_party_adjustment_narration check (narration is null
        or (length(btrim(narration)) between 1 and 200 and narration !~ '[[:cntrl:]]')),
    constraint ck_party_adjustment_reversed check ((status = 'REVERSED') = (reversed_at is not null)
        and (reversed_at is null) = (reversed_by is null) and (reversed_at is null) = (reversal_reason is null)
        and (reversal_reason is null or (length(btrim(reversal_reason)) between 1 and 200
            and reversal_reason !~ '[[:cntrl:]]'))),
    constraint ck_party_adjustment_idempotency check ((idempotency_key is null) = (request_hash is null)
        and (idempotency_key is null or idempotency_key ~ '^[A-Za-z0-9._:-]{8,64}$')),
    constraint uq_party_adjustment_tenant_id unique (id, tenant_id),
    constraint uq_party_adjustment_doc_no unique (tenant_id, branch_id, fy_id, doc_no)
);
create unique index ux_party_adjustment_idempotency on party_adjustment (tenant_id, created_by, idempotency_key)
    where idempotency_key is not null;
create index ix_party_adjustment_customer on party_adjustment (tenant_id, customer_id, doc_date desc, id desc);
create index ix_party_adjustment_list on party_adjustment (tenant_id, kind, doc_date desc, id desc);

-- A posted document never changes what it says; only the one-way reversal may touch it.
create function party_adjustment_guard() returns trigger language plpgsql as $$
begin
    if tg_op = 'DELETE' then
        raise exception 'a contra voucher or interest note is never deleted: reverse it' using errcode = 'check_violation';
    end if;
    if old.status = 'REVERSED' then
        raise exception 'a reversed document is final' using errcode = 'check_violation';
    end if;
    if new.id <> old.id or new.tenant_id <> old.tenant_id or new.branch_id <> old.branch_id or new.fy_id <> old.fy_id
       or new.kind <> old.kind or new.doc_no <> old.doc_no or new.doc_date <> old.doc_date
       or new.customer_id <> old.customer_id or new.supplier_id is distinct from old.supplier_id
       or new.amount <> old.amount or new.lines is distinct from old.lines
       or new.interest_pct is distinct from old.interest_pct or new.interest_basis is distinct from old.interest_basis
       or new.interest_as_of is distinct from old.interest_as_of or new.narration is distinct from old.narration
       or new.created_by <> old.created_by or new.created_at <> old.created_at
       or new.idempotency_key is distinct from old.idempotency_key or new.request_hash is distinct from old.request_hash then
        raise exception 'what a posted document says cannot be edited: reverse it and issue it again'
            using errcode = 'check_violation';
    end if;
    if new.status <> 'REVERSED' then
        raise exception 'a posted document can only be reversed, once' using errcode = 'check_violation';
    end if;
    return new;
end $$;
create trigger trg_party_adjustment_guard before update or delete on party_adjustment
    for each row execute function party_adjustment_guard();

alter table party_adjustment enable row level security;
create policy tenant_isolation on party_adjustment using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('accounting.adjustment.view', 'See contra vouchers and interest notes'),
    ('accounting.adjustment.manage', 'Issue and reverse contra vouchers and interest notes');
insert into role_permission (role, permission_code) values
    ('OWNER', 'accounting.adjustment.view'), ('ACCOUNTANT', 'accounting.adjustment.view'),
    ('OWNER', 'accounting.adjustment.manage'), ('ACCOUNTANT', 'accounting.adjustment.manage');

insert into setting_definition (key, value_type, list_code, default_value, min_value, max_value, sort_order,
                                label, help, group_code)
select k.key, 'BOOLEAN', null, 'false', null, null, (select coalesce(max(sort_order), 0) from setting_definition) + k.n,
       k.label, k.help, 'PARTIES'
  from (values
    ('party.contra_enabled', 1, 'Set what a business owes against what you owe them',
     'Lets you post a contra voucher for a business that is both a customer and a supplier, reducing both balances by the same amount. Needs their agreement; off until a CA confirms the rule.'),
    ('party.interest_note_enabled', 2, 'Issue interest debit notes',
     'Lets you charge the interest on overdue invoices to a customer as a debit note. GST on interest is not worked out here; off until the tax rule is confirmed.')
  ) as k(key, n, label, help);
