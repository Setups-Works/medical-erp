-- returns: sales returns from a customer (RET-01, POS-12; /sales/returns "Return management" = the history).
-- This file creates the tables and the permission the HISTORY needs. Creating a return against a posted invoice,
-- posting it (stock back only if saleable, credit note, GST) and exchange are NOT built: there is no posted sales
-- invoice yet (POS billing and posting are not built), so no row can exist outside tests and the list shows its
-- empty state.
-- Rules in this file are mine (Prakalya to confirm):
--  * lifecycle (closed, like sales_invoice / purchase_return): DRAFT -> POSTED, or DRAFT -> CANCELLED; a posted return
--    is never edited or deleted (AGENTS.md rule 6), a mistake is fixed with another document;
--  * a return belongs to one branch and may name the sales invoice it goes against (same tenant AND branch); a walk-in
--    customer is party_id null with the name kept in customer_name (a snapshot, like sales_invoice);
--  * the reason is one of the platform list sales_return_reason (four neutral reasons, the builder's choice);
--  * a line is restocked only when marked SALEABLE ("stock back only if saleable", RET-01 / returns AGENTS.md rule 2).
--    restock_state is a MARK: nothing is restocked or moved here, posting does that later through inventory;
--  * amounts are a snapshot of the original sales line (rate and GST), never recomputed from the masters.

-- A return line points at the invoice line it returns; that needs a tenant-safe key on sales_line.
alter table sales_line add constraint uq_sales_line_tenant_id unique (id, tenant_id);

create table sales_return (
    id               uuid          primary key,
    tenant_id        uuid          not null references tenant (id),
    branch_id        uuid          not null,
    fy_id            uuid          not null,
    return_no        varchar(40)   not null,
    return_date      date          not null,
    sales_invoice_id uuid,
    party_id         uuid,
    customer_name    varchar(200),
    reason_list      varchar(50)   not null default 'sales_return_reason',
    reason_code      varchar(30)   not null,
    notes            varchar(500),
    status           varchar(10)   not null default 'DRAFT',
    taxable_total    numeric(18,4) not null default 0,
    cgst_total       numeric(18,4) not null default 0,
    sgst_total       numeric(18,4) not null default 0,
    igst_total       numeric(18,4) not null default 0,
    cess_total       numeric(18,4) not null default 0,
    round_off        numeric(18,4) not null default 0,
    grand_total      numeric(18,4) not null default 0,
    idempotency_key  uuid,
    posted_at        timestamptz,
    cancelled_at     timestamptz,
    cancel_reason    varchar(200),
    created_at       timestamptz   not null,
    created_by       uuid,
    updated_at       timestamptz   not null,
    updated_by       uuid,
    version          bigint        not null default 0,
    constraint fk_sales_return_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint fk_sales_return_fy foreign key (fy_id, tenant_id) references financial_year (id, tenant_id),
    constraint fk_sales_return_party foreign key (party_id, tenant_id) references party (id, tenant_id),
    -- an invoice is optional (null is not checked); when named it is the tenant's own, in the same branch
    constraint fk_sales_return_invoice foreign key (sales_invoice_id, tenant_id, branch_id)
        references sales_invoice (id, tenant_id, branch_id),
    constraint ck_sales_return_reason_list check (reason_list = 'sales_return_reason'),
    constraint fk_sales_return_reason foreign key (reason_list, reason_code) references lookup_option (list_code, code),
    constraint ck_sales_return_status check (status in ('DRAFT', 'POSTED', 'CANCELLED')),
    constraint ck_sales_return_no check (length(btrim(return_no)) between 1 and 40),
    constraint ck_sales_return_customer_name check (customer_name is null
        or (length(btrim(customer_name)) between 1 and 200 and customer_name !~ '[[:cntrl:]]')),
    constraint ck_sales_return_notes check (notes is null or length(btrim(notes)) between 1 and 500),
    constraint ck_sales_return_amounts check (taxable_total >= 0 and cgst_total >= 0 and sgst_total >= 0
        and igst_total >= 0 and cess_total >= 0 and grand_total >= 0),
    -- posted_at: set exactly when the return is POSTED; cancelled_at / cancel_reason exactly when CANCELLED.
    constraint ck_sales_return_posted check ((status = 'POSTED') = (posted_at is not null)),
    constraint ck_sales_return_cancelled check ((status = 'CANCELLED') = (cancelled_at is not null)),
    constraint ck_sales_return_cancel_reason check ((status = 'CANCELLED') = (cancel_reason is not null)
        and (cancel_reason is null or length(btrim(cancel_reason)) between 1 and 200)),
    constraint uq_sales_return_tenant_id unique (id, tenant_id),
    constraint uq_sales_return_branch unique (id, tenant_id, branch_id),
    constraint uq_sales_return_no unique (tenant_id, branch_id, fy_id, return_no)
);
create unique index ux_sales_return_idempotency on sales_return (tenant_id, idempotency_key)
    where idempotency_key is not null;
create index ix_sales_return_list on sales_return (tenant_id, return_date desc, id desc);
create index ix_sales_return_branch on sales_return (tenant_id, branch_id, return_date desc);
create index ix_sales_return_party on sales_return (tenant_id, party_id, return_date desc) where party_id is not null;
create index ix_sales_return_invoice on sales_return (tenant_id, sales_invoice_id) where sales_invoice_id is not null;
create index ix_sales_return_status on sales_return (tenant_id, status);

create table sales_return_line (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    branch_id       uuid          not null,
    return_id       uuid          not null,
    line_no         integer       not null,
    sales_line_id   uuid,
    item_id         uuid          not null references item (id),
    item_name       varchar(200)  not null,
    batch_id        uuid,
    batch_no        varchar(40),
    qty             numeric(18,4) not null,
    rate            numeric(18,4) not null,
    gst_rate        numeric(7,4)  not null,
    taxable         numeric(18,4) not null,
    cgst            numeric(18,4) not null default 0,
    sgst            numeric(18,4) not null default 0,
    igst            numeric(18,4) not null default 0,
    line_total      numeric(18,4) not null,
    restock_state   varchar(12)   not null default 'PENDING',
    created_at      timestamptz   not null,
    created_by      uuid,
    updated_at      timestamptz   not null,
    updated_by      uuid,
    version         bigint        not null default 0,
    -- the line is in the same branch as its return, returns a batch of that branch and (when named) a line of the
    -- tenant's own invoice
    constraint fk_sales_return_line_return foreign key (return_id, tenant_id, branch_id)
        references sales_return (id, tenant_id, branch_id),
    constraint fk_sales_return_line_batch foreign key (batch_id, tenant_id, branch_id)
        references batch (id, tenant_id, branch_id),
    constraint fk_sales_return_line_sales_line foreign key (sales_line_id, tenant_id)
        references sales_line (id, tenant_id),
    constraint ck_sales_return_line_no check (line_no >= 1),
    constraint ck_sales_return_line_item_name check (length(btrim(item_name)) between 1 and 200),
    constraint ck_sales_return_line_batch_no check (batch_no is null or length(btrim(batch_no)) between 1 and 40),
    constraint ck_sales_return_line_qty check (qty > 0 and qty < 100000),
    constraint ck_sales_return_line_money check (rate >= 0 and rate < 1000000 and taxable >= 0 and cgst >= 0
        and sgst >= 0 and igst >= 0 and line_total >= 0),
    constraint ck_sales_return_line_gst_rate check (gst_rate >= 0),
    -- PENDING = the pharmacist has not decided yet; only SALEABLE goes back to stock when the return is posted
    constraint ck_sales_return_line_restock check (restock_state in ('SALEABLE', 'NOT_SALEABLE', 'PENDING')),
    constraint uq_sales_return_line_no unique (return_id, line_no)
);
create index ix_sales_return_line_return on sales_return_line (tenant_id, return_id);
create index ix_sales_return_line_item on sales_return_line (tenant_id, item_id);
create index ix_sales_return_line_sales_line on sales_return_line (tenant_id, sales_line_id)
    where sales_line_id is not null;

alter table sales_return enable row level security;
create policy tenant_isolation on sales_return using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table sales_return_line enable row level security;
create policy tenant_isolation on sales_return_line using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- ---------- reasons (the builder's choice: four neutral reasons; Prakalya to confirm) ----------
insert into lookup_option (list_code, code, label, sort_order) values
    ('sales_return_reason', 'CUSTOMER_CHANGED_MIND', 'Customer changed mind', 1),
    ('sales_return_reason', 'WRONG_ITEM', 'Wrong item given', 2),
    ('sales_return_reason', 'DAMAGED', 'Damaged', 3),
    ('sales_return_reason', 'EXPIRED', 'Expired', 4);

-- ---------- permission (seed) ----------
-- The permission module 'returns' exists since V202612080900. PAGES.md: Sales returns is for OW BM PH BO.
insert into permission (code, description) values
    ('returns.sales.view', 'See sales returns from customers');
insert into role_permission (role, permission_code) values
    ('OWNER', 'returns.sales.view'),
    ('BRANCH_MANAGER', 'returns.sales.view'),
    ('PHARMACIST', 'returns.sales.view'),
    ('BILLING_OPERATOR', 'returns.sales.view');
