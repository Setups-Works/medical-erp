-- inventory: stock inward / outward vouchers (IJX-01, /inventory/stock-vouchers).
-- A voucher moves stock without a purchase or a sale: samples and free goods received from a company (inward), samples given,
-- own use or a donation (outward). It posts at once, writes ledger rows only (VOUCHER_IN / VOUCHER_OUT, AGENTS.md rule 4), is
-- never edited, and a wrong one is reversed (opposite ledger rows). The reasons are platform lists, not code.
-- Rules marked "mine" are the builder's (RESEARCHED_ANSWERS.md).

alter table inventory_movement drop constraint ck_inventory_movement_type;
alter table inventory_movement add constraint ck_inventory_movement_type check (movement_type in ('PURCHASE', 'SALE', 'SALES_RETURN',
    'PURCHASE_RETURN', 'EXPIRY_RETURN', 'TRANSFER_OUT', 'TRANSFER_IN', 'ADJUSTMENT', 'OPENING', 'COUNT', 'VOUCHER_IN', 'VOUCHER_OUT'));

insert into lookup_option (list_code, code, label, sort_order) values
    ('document_type', 'SV', 'Stock voucher', 32),
    ('stock_voucher_in_reason', 'SAMPLE_RECEIVED', 'Samples received', 10),
    ('stock_voucher_in_reason', 'FREE_GOODS', 'Free goods from a company', 20),
    ('stock_voucher_in_reason', 'SCHEME_BONUS', 'Scheme bonus stock', 30),
    ('stock_voucher_out_reason', 'SAMPLE_GIVEN', 'Samples given', 10),
    ('stock_voucher_out_reason', 'OWN_USE', 'Own use', 20),
    ('stock_voucher_out_reason', 'DONATION', 'Donation', 30);

create table stock_voucher (
    id               uuid          primary key,
    tenant_id        uuid          not null references tenant (id),
    branch_id        uuid          not null references branch (id),
    fy_id            uuid          not null references financial_year (id),
    doc_no           varchar(40)   not null,
    doc_date         date          not null,
    direction        varchar(3)    not null,
    reason_code      varchar(50)   not null,
    party_name       varchar(200),
    reference        varchar(60),
    notes            varchar(300),
    status           varchar(10)   not null default 'POSTED',
    idempotency_key  uuid,
    reversed_at      timestamptz,
    reversed_by      uuid,
    reverse_reason   varchar(200),
    created_at       timestamptz   not null,
    created_by       uuid,
    updated_at       timestamptz   not null,
    updated_by       uuid,
    version          bigint        not null default 0,
    constraint uq_stock_voucher_id_tenant unique (id, tenant_id),
    constraint uq_stock_voucher_no unique (tenant_id, branch_id, fy_id, doc_no),
    constraint ck_stock_voucher_direction check (direction in ('IN', 'OUT')),
    constraint ck_stock_voucher_status check (status in ('POSTED', 'REVERSED')),
    constraint ck_stock_voucher_reason check (reason_code ~ '^[A-Z0-9_]{1,50}$'),
    constraint ck_stock_voucher_text check ((party_name is null or (party_name = btrim(party_name) and char_length(party_name) between 1 and 200 and party_name !~ '[[:cntrl:]]'))
        and (reference is null or (reference = btrim(reference) and char_length(reference) between 1 and 60 and reference !~ '[[:cntrl:]]'))
        and (notes is null or (notes = btrim(notes) and char_length(notes) between 1 and 300 and notes !~ '[[:cntrl:]]'))),
    constraint ck_stock_voucher_reversed check ((status = 'REVERSED') = (reversed_at is not null) and (status = 'REVERSED') = (reverse_reason is not null))
);
create unique index ux_stock_voucher_idem on stock_voucher (tenant_id, idempotency_key) where idempotency_key is not null;
create index ix_stock_voucher_list on stock_voucher (tenant_id, branch_id, doc_date desc);

create table stock_voucher_line (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    voucher_id  uuid          not null,
    line_no     integer       not null,
    item_id     uuid          not null,
    batch_id    uuid          not null,
    batch_no    varchar(40)   not null,
    expiry_date date          not null,
    mrp         numeric(18,4) not null,
    unit_cost   numeric(18,4) not null default 0,
    qty         numeric(18,4) not null,
    created_at  timestamptz   not null,
    created_by  uuid,
    constraint fk_stock_voucher_line foreign key (voucher_id, tenant_id) references stock_voucher (id, tenant_id),
    constraint uq_stock_voucher_line_no unique (voucher_id, line_no),
    constraint uq_stock_voucher_line_batch unique (voucher_id, batch_id),
    constraint ck_stock_voucher_line_qty check (qty > 0),
    constraint ck_stock_voucher_line_money check (mrp >= 0 and unit_cost >= 0)
);
create index ix_stock_voucher_line_item on stock_voucher_line (tenant_id, item_id);

alter table stock_voucher enable row level security;
create policy tenant_isolation on stock_voucher using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table stock_voucher_line enable row level security;
create policy tenant_isolation on stock_voucher_line using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('inventory.voucher.view', 'See stock inward and outward vouchers'),
    ('inventory.voucher.manage', 'Post and reverse stock inward and outward vouchers');
insert into role_permission (role, permission_code)
select r.role, p.code from (values ('OWNER'), ('BRANCH_MANAGER'), ('INVENTORY_MANAGER')) as r(role),
       (values ('inventory.voucher.view'), ('inventory.voucher.manage')) as p(code);
