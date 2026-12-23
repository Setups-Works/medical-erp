-- Sub-stockists (WHS-18, /wholesale/sub-stockists). A sub-stockist is one of the tenant's retailers who resells onwards.
-- Stock reaches them on ordinary posted wholesale bills (no second stock ledger, no second tax rule); their claims are
-- ordinary customer claims. Only what has no home yet is stored here: the arrangement, what they report having sold
-- onwards (secondary sales) and what was settled with them. What they hold is never stored: it is read from the
-- documents. A posted secondary sale or settlement is never edited, only cancelled with a reason.
create table sub_stockist (
    id                 uuid          primary key,
    tenant_id          uuid          not null references tenant (id),
    party_id           uuid          not null,
    -- the arrangement starts here: bills and returns before it are not counted
    start_date         date          not null,
    -- margin paid on their secondary sales at settlement; null = none agreed
    commission_percent numeric(5,2),
    territory          varchar(100),
    notes              varchar(500),
    active             boolean       not null default true,
    created_at         timestamptz   not null,
    created_by         uuid,
    updated_at         timestamptz   not null,
    updated_by         uuid,
    version            bigint        not null default 0,
    constraint fk_sub_stockist_party foreign key (party_id, tenant_id) references party (id, tenant_id),
    constraint ck_sub_stockist_commission check (commission_percent is null or commission_percent between 0 and 100),
    constraint ck_sub_stockist_territory check (territory is null or length(btrim(territory)) between 1 and 100),
    constraint ck_sub_stockist_notes check (notes is null or length(btrim(notes)) between 1 and 500),
    constraint uq_sub_stockist_tenant_id unique (id, tenant_id),
    constraint uq_sub_stockist_party unique (tenant_id, party_id)
);

create table sub_stockist_sale (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    sub_stockist_id uuid          not null,
    doc_date        date          not null,
    sold_to         varchar(150)  not null,
    reference       varchar(40),
    notes           varchar(500),
    total           numeric(18,4) not null,
    status          varchar(10)   not null default 'POSTED',
    cancel_reason   varchar(200),
    cancelled_at    timestamptz,
    idempotency_key uuid          not null,
    created_at      timestamptz   not null,
    created_by      uuid,
    updated_at      timestamptz   not null,
    updated_by      uuid,
    version         bigint        not null default 0,
    constraint fk_sub_stockist_sale_owner foreign key (sub_stockist_id, tenant_id) references sub_stockist (id, tenant_id),
    constraint ck_sub_stockist_sale_status check (status in ('POSTED', 'CANCELLED')),
    constraint ck_sub_stockist_sale_sold_to check (length(btrim(sold_to)) between 1 and 150),
    constraint ck_sub_stockist_sale_reference check (reference is null or length(btrim(reference)) between 1 and 40),
    constraint ck_sub_stockist_sale_notes check (notes is null or length(btrim(notes)) between 1 and 500),
    constraint ck_sub_stockist_sale_total check (total >= 0 and total < 10000000000),
    constraint ck_sub_stockist_sale_cancel check ((status = 'CANCELLED') = (cancelled_at is not null)
        and (status = 'CANCELLED') = (cancel_reason is not null)
        and (cancel_reason is null or length(btrim(cancel_reason)) between 1 and 200)),
    constraint uq_sub_stockist_sale_tenant_id unique (id, tenant_id),
    constraint uq_sub_stockist_sale_key unique (tenant_id, idempotency_key)
);
create index ix_sub_stockist_sale_list on sub_stockist_sale (tenant_id, sub_stockist_id, doc_date desc, id desc);

create table sub_stockist_sale_line (
    id        uuid          primary key,
    tenant_id uuid          not null references tenant (id),
    sale_id   uuid          not null,
    line_no   integer       not null,
    item_id   uuid          not null,
    batch_no  varchar(40),
    qty       numeric(18,4) not null,
    free_qty  numeric(18,4) not null default 0,
    rate      numeric(18,4) not null,
    amount    numeric(18,4) not null,
    constraint fk_sub_stockist_sale_line_sale foreign key (sale_id, tenant_id) references sub_stockist_sale (id, tenant_id),
    constraint fk_sub_stockist_sale_line_item foreign key (item_id, tenant_id) references item (id, tenant_id),
    constraint ck_sub_stockist_sale_line_no check (line_no >= 1),
    constraint ck_sub_stockist_sale_line_batch check (batch_no is null or length(btrim(batch_no)) between 1 and 40),
    constraint ck_sub_stockist_sale_line_qty check (qty >= 0 and free_qty >= 0 and qty + free_qty > 0
        and qty < 100000 and free_qty < 100000),
    constraint ck_sub_stockist_sale_line_rate check (rate >= 0 and rate < 1000000),
    constraint ck_sub_stockist_sale_line_amount check (amount >= 0 and amount < 10000000000),
    constraint uq_sub_stockist_sale_line_no unique (sale_id, line_no)
);
create index ix_sub_stockist_sale_line_item on sub_stockist_sale_line (tenant_id, item_id);

create table sub_stockist_settlement (
    id                 uuid          primary key,
    tenant_id          uuid          not null references tenant (id),
    sub_stockist_id    uuid          not null,
    period_from        date          not null,
    period_to          date          not null,
    -- figures as they stood when settled
    secondary_value    numeric(18,4) not null,
    commission_percent numeric(5,2)  not null,
    commission_amount  numeric(18,4) not null,
    claims_count       integer       not null,
    claims_credited    numeric(18,4) not null,
    -- the credit note that paid the commission; required when there is one to pay
    credit_note_no     varchar(40),
    credit_note_date   date,
    notes              varchar(500),
    status             varchar(10)   not null default 'SETTLED',
    cancel_reason      varchar(200),
    cancelled_at       timestamptz,
    idempotency_key    uuid          not null,
    created_at         timestamptz   not null,
    created_by         uuid,
    updated_at         timestamptz   not null,
    updated_by         uuid,
    version            bigint        not null default 0,
    constraint fk_sub_stockist_settlement_owner foreign key (sub_stockist_id, tenant_id) references sub_stockist (id, tenant_id),
    constraint ck_sub_stockist_settlement_period check (period_to >= period_from),
    constraint ck_sub_stockist_settlement_status check (status in ('SETTLED', 'CANCELLED')),
    constraint ck_sub_stockist_settlement_figures check (secondary_value >= 0 and commission_percent between 0 and 100
        and commission_amount >= 0 and claims_count >= 0 and claims_credited >= 0),
    constraint ck_sub_stockist_settlement_credit check ((credit_note_no is null) = (credit_note_date is null)
        and (commission_amount = 0 or credit_note_no is not null)
        and (credit_note_no is null or length(btrim(credit_note_no)) between 1 and 40)),
    constraint ck_sub_stockist_settlement_notes check (notes is null or length(btrim(notes)) between 1 and 500),
    constraint ck_sub_stockist_settlement_cancel check ((status = 'CANCELLED') = (cancelled_at is not null)
        and (status = 'CANCELLED') = (cancel_reason is not null)
        and (cancel_reason is null or length(btrim(cancel_reason)) between 1 and 200)),
    constraint uq_sub_stockist_settlement_key unique (tenant_id, idempotency_key)
);
-- Overlapping periods are refused by the service under a lock on the sub-stockist (no btree_gist here); this index
-- stops the same period being settled twice whatever writes it.
create unique index ux_sub_stockist_settlement_period on sub_stockist_settlement (tenant_id, sub_stockist_id, period_from)
    where status = 'SETTLED';

alter table sub_stockist enable row level security;
create policy tenant_isolation on sub_stockist using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table sub_stockist_sale enable row level security;
create policy tenant_isolation on sub_stockist_sale using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table sub_stockist_sale_line enable row level security;
create policy tenant_isolation on sub_stockist_sale_line using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table sub_stockist_settlement enable row level security;
create policy tenant_isolation on sub_stockist_settlement using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('sales.substockist.view', 'See sub-stockists, the stock they hold, their sales, claims and settlements'),
    ('sales.substockist.manage', 'Add sub-stockists, record their sales and settle with them');
insert into role_permission (role, permission_code) values
    ('OWNER', 'sales.substockist.view'), ('OWNER', 'sales.substockist.manage'),
    ('BRANCH_MANAGER', 'sales.substockist.view'), ('BRANCH_MANAGER', 'sales.substockist.manage'),
    ('ACCOUNTANT', 'sales.substockist.view'), ('ACCOUNTANT', 'sales.substockist.manage');
