-- party: outstanding bills brought in when a business starts using MENO (PLT-16, AUT-10, PLT-26).
-- One row is one bill the party still owes (supplier: we owe them, side CR) or still owes us (customer, retailer: side DR),
-- with its own date and due date so it can be aged. The party's opening balance (party.opening_balance) stays the total of
-- the books start; an import of bills keeps it equal to the sum of the bills, so the ledgers do not change.
--
-- ⚠ Builder's choices, Prakalya to confirm: one side per party type, bills are never edited here (a wrong one is
-- fixed by a new import after the opening balance is cleared).

create table party_opening_bill (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    party_id    uuid          not null,
    bill_no     varchar(40)   not null,
    bill_date   date          not null,
    due_date    date          not null,
    amount      numeric(18,4) not null,
    side        char(2)       not null,
    created_at  timestamptz   not null,
    created_by  uuid,
    updated_at  timestamptz   not null,
    updated_by  uuid,
    version     bigint        not null default 0,
    constraint fk_party_opening_bill_party foreign key (party_id, tenant_id) references party (id, tenant_id),
    constraint ck_party_opening_bill_no check (bill_no = btrim(bill_no) and char_length(bill_no) >= 1 and bill_no !~ '[[:cntrl:]]'),
    constraint ck_party_opening_bill_amount check (amount > 0 and amount < 10000000000000),
    constraint ck_party_opening_bill_side check (side in ('DR', 'CR')),
    constraint ck_party_opening_bill_due check (due_date >= bill_date)
);
create unique index ux_party_opening_bill_no on party_opening_bill (tenant_id, party_id, lower(bill_no));
create index ix_party_opening_bill_party on party_opening_bill (tenant_id, party_id, due_date);
alter table party_opening_bill enable row level security;
create policy tenant_isolation on party_opening_bill using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());


-- Column names of the five source programs for this type: unconfirmed (R-58, confidence C), read only while
-- the setting imports.sources_enabled is on.
insert into import_source_alias (source_code, import_type, column_key, alias) values
    ('marg', 'opening_bills', 'name', 'Party Name'),
    ('marg', 'opening_bills', 'billNo', 'Bill No'),
    ('marg', 'opening_bills', 'billNo', 'Invoice No'),
    ('marg', 'opening_bills', 'billNo', 'Ref No'),
    ('marg', 'opening_bills', 'billDate', 'Bill Date'),
    ('marg', 'opening_bills', 'dueDate', 'Due Date'),
    ('marg', 'opening_bills', 'amount', 'Pending Amount'),
    ('marg', 'opening_bills', 'amount', 'Outstanding'),
    ('tally', 'opening_bills', 'name', 'Party Name'),
    ('tally', 'opening_bills', 'billNo', 'Bill No'),
    ('tally', 'opening_bills', 'billNo', 'Invoice No'),
    ('tally', 'opening_bills', 'billNo', 'Ref No'),
    ('tally', 'opening_bills', 'billDate', 'Bill Date'),
    ('tally', 'opening_bills', 'dueDate', 'Due Date'),
    ('tally', 'opening_bills', 'amount', 'Pending Amount'),
    ('tally', 'opening_bills', 'amount', 'Outstanding'),
    ('busy', 'opening_bills', 'name', 'Party Name'),
    ('busy', 'opening_bills', 'billNo', 'Bill No'),
    ('busy', 'opening_bills', 'billNo', 'Invoice No'),
    ('busy', 'opening_bills', 'billNo', 'Ref No'),
    ('busy', 'opening_bills', 'billDate', 'Bill Date'),
    ('busy', 'opening_bills', 'dueDate', 'Due Date'),
    ('busy', 'opening_bills', 'amount', 'Pending Amount'),
    ('busy', 'opening_bills', 'amount', 'Outstanding'),
    ('vyapar', 'opening_bills', 'name', 'Party Name'),
    ('vyapar', 'opening_bills', 'billNo', 'Bill No'),
    ('vyapar', 'opening_bills', 'billNo', 'Invoice No'),
    ('vyapar', 'opening_bills', 'billNo', 'Ref No'),
    ('vyapar', 'opening_bills', 'billDate', 'Bill Date'),
    ('vyapar', 'opening_bills', 'dueDate', 'Due Date'),
    ('vyapar', 'opening_bills', 'amount', 'Pending Amount'),
    ('vyapar', 'opening_bills', 'amount', 'Outstanding'),
    ('gofrugal', 'opening_bills', 'name', 'Party Name'),
    ('gofrugal', 'opening_bills', 'billNo', 'Bill No'),
    ('gofrugal', 'opening_bills', 'billNo', 'Invoice No'),
    ('gofrugal', 'opening_bills', 'billNo', 'Ref No'),
    ('gofrugal', 'opening_bills', 'billDate', 'Bill Date'),
    ('gofrugal', 'opening_bills', 'dueDate', 'Due Date'),
    ('gofrugal', 'opening_bills', 'amount', 'Pending Amount'),
    ('gofrugal', 'opening_bills', 'amount', 'Outstanding');
