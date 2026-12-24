-- sales: suspended (held) bills (POS-09, /sales/pos/held). A bill the counter sets aside while the customer fetches
-- something, so the next customer can be served. The POS screen is not built yet; the holding is its own record that the
-- POS will call: hold, list, read, discard. Resuming a held bill into a real bill belongs to the POS (it sets status
-- RESUMED later), so only HELD and DISCARDED are written today.
--
-- What a held bill is NOT: it reserves no stock (INV-17 stock reservation is P5), works out no price or tax, takes no
-- invoice number. Lines keep exactly what the POS sent (a snapshot) and are never recomputed. A held bill is read-only:
-- to change it, hold a new one. Discarding is soft (status DISCARDED); nothing is ever deleted.
--
-- Builder's rules, Prakalya to confirm: label up to 60 characters, notes up to 200; quantity above 0 with 4 decimals,
-- free quantity 0 or more; MRP and rate 0 or more (below 10 million); discount 0 to 100; a medicine may appear on more
-- than one line (two batches of the same medicine); the number of lines (100) and of open held bills per branch (50) are
-- configuration (meno.sales.held-max-lines, meno.sales.held-max-open), not constraints. Access: sales.held.view and
-- sales.held.manage for the owner, branch manager, pharmacist and billing operator (PAGES.md: OW BM PH BO).

create table held_bill (
    id               uuid          primary key,
    tenant_id        uuid          not null references tenant (id),
    branch_id        uuid          not null,
    held_by          uuid          not null references app_user (id),
    label            varchar(60),
    party_id         uuid,
    customer_name    varchar(200),
    notes            varchar(200),
    status           varchar(10)   not null default 'HELD',
    held_at          timestamptz   not null,
    discarded_at     timestamptz,
    discarded_by     uuid          references app_user (id),
    idempotency_key  uuid,
    created_at       timestamptz   not null,
    created_by       uuid,
    updated_at       timestamptz   not null,
    updated_by       uuid,
    version          bigint        not null default 0,
    constraint fk_held_bill_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint fk_held_bill_party foreign key (party_id, tenant_id) references party (id, tenant_id),
    constraint ck_held_bill_status check (status in ('HELD', 'DISCARDED', 'RESUMED')),
    constraint ck_held_bill_label check (label is null or (label = btrim(label) and char_length(label) between 1 and 60
        and label !~ '[[:cntrl:]]')),
    constraint ck_held_bill_customer_name check (customer_name is null or (customer_name = btrim(customer_name)
        and char_length(customer_name) between 1 and 200 and customer_name !~ '[[:cntrl:]]')),
    constraint ck_held_bill_notes check (notes is null or (notes = btrim(notes) and char_length(notes) between 1 and 200
        and notes !~ '[[:cntrl:]]')),
    -- discarded_at / discarded_by are set exactly when the bill is DISCARDED.
    constraint ck_held_bill_discarded check ((status = 'DISCARDED') = (discarded_at is not null)
        and (discarded_at is null) = (discarded_by is null)),
    constraint uq_held_bill_tenant_id unique (id, tenant_id)
);
-- A retried hold (same Idempotency-Key from the same person) returns the first bill instead of a second one.
create unique index ux_held_bill_idempotency on held_bill (tenant_id, held_by, idempotency_key)
    where idempotency_key is not null;
create index ix_held_bill_list on held_bill (tenant_id, branch_id, status, held_at desc, id desc);
create index ix_held_bill_holder on held_bill (tenant_id, held_by, status, held_at desc);
create index ix_held_bill_party on held_bill (tenant_id, party_id) where party_id is not null;

create table held_bill_line (
    id             uuid           primary key,
    tenant_id      uuid           not null references tenant (id),
    held_bill_id   uuid           not null,
    line_no        integer        not null,
    item_id        uuid           not null references item (id),
    item_name      varchar(200)   not null,
    batch_id       uuid           references batch (id),
    batch_no       varchar(40),
    qty            numeric(18,4)  not null,
    free_qty       numeric(18,4)  not null default 0,
    mrp            numeric(18,4),
    rate           numeric(18,4),
    discount_pct   numeric(7,4),
    created_at     timestamptz    not null,
    created_by     uuid,
    updated_at     timestamptz    not null,
    updated_by     uuid,
    version        bigint         not null default 0,
    constraint fk_held_bill_line_bill foreign key (held_bill_id, tenant_id) references held_bill (id, tenant_id),
    constraint ck_held_bill_line_no check (line_no >= 1),
    constraint ck_held_bill_line_item_name check (item_name = btrim(item_name) and char_length(item_name) >= 1),
    constraint ck_held_bill_line_batch check ((batch_id is null) = (batch_no is null)
        and (batch_no is null or char_length(btrim(batch_no)) between 1 and 40)),
    constraint ck_held_bill_line_qty check (qty > 0 and qty < 100000),
    constraint ck_held_bill_line_free_qty check (free_qty >= 0 and free_qty < 100000),
    constraint ck_held_bill_line_mrp check (mrp is null or (mrp >= 0 and mrp < 10000000)),
    constraint ck_held_bill_line_rate check (rate is null or (rate >= 0 and rate < 10000000)),
    constraint ck_held_bill_line_discount check (discount_pct is null or (discount_pct >= 0 and discount_pct <= 100)),
    constraint uq_held_bill_line_no unique (held_bill_id, line_no)
);
create index ix_held_bill_line_bill on held_bill_line (tenant_id, held_bill_id, line_no);
create index ix_held_bill_line_item on held_bill_line (tenant_id, item_id);

alter table held_bill enable row level security;
create policy tenant_isolation on held_bill using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table held_bill_line enable row level security;
create policy tenant_isolation on held_bill_line using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- Holding and discarding is counter work, so the same four roles view and manage. Any holder of sales.held.manage may
-- discard any held bill of the business, not only the person who held it (the counter changes shifts).
insert into permission (code, description) values
    ('sales.held.view', 'See suspended (held) bills'),
    ('sales.held.manage', 'Hold bills and discard held bills');
insert into role_permission (role, permission_code) values
    ('OWNER', 'sales.held.view'),
    ('OWNER', 'sales.held.manage'),
    ('BRANCH_MANAGER', 'sales.held.view'),
    ('BRANCH_MANAGER', 'sales.held.manage'),
    ('PHARMACIST', 'sales.held.view'),
    ('PHARMACIST', 'sales.held.manage'),
    ('BILLING_OPERATOR', 'sales.held.view'),
    ('BILLING_OPERATOR', 'sales.held.manage');
