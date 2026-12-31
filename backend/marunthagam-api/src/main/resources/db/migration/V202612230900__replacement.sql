-- Replacement management (RET-07, /returns/replacements): goods a customer returned are replaced in kind instead of a credit note.
-- A replacement is a numbered promise (series RPL) against lines of a customer's sales return. Each time replacement goods go out on a
-- posted invoice (its lines marked `replacement`, WHS-15) the supply is recorded here against the promise; when every line is fully
-- replaced the replacement is FULFILLED. It moves no stock and no money: the replacement invoice does that (stock ledger, GST). A
-- return is either credited or replaced: the quantity promised never exceeds the quantity returned (builder's rule, R-70).
insert into lookup_option (list_code, code, label, sort_order) values ('document_type', 'RPL', 'Replacement', 36);

alter table sales_return_line add constraint uq_sales_return_line_tenant_id unique (id, tenant_id);

create table replacement (
    id              uuid         primary key,
    tenant_id       uuid         not null references tenant (id),
    branch_id       uuid         not null,
    fy_id           uuid         not null,
    doc_no          varchar(40)  not null,
    doc_date        date         not null,
    customer_id     uuid         not null,
    notes           varchar(300),
    status          varchar(10)  not null default 'OPEN',
    fulfilled_at    timestamptz,
    cancelled_at    timestamptz,
    cancel_reason   varchar(200),
    idempotency_key uuid,
    created_at      timestamptz  not null,
    created_by      uuid,
    updated_at      timestamptz  not null,
    updated_by      uuid,
    version         bigint       not null default 0,
    constraint fk_replacement_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint fk_replacement_fy foreign key (fy_id, tenant_id) references financial_year (id, tenant_id),
    constraint fk_replacement_customer foreign key (customer_id, tenant_id) references party (id, tenant_id),
    constraint ck_replacement_status check (status in ('OPEN', 'FULFILLED', 'CANCELLED')),
    constraint ck_replacement_doc_no check (length(btrim(doc_no)) between 1 and 40),
    constraint ck_replacement_notes check (notes is null or length(btrim(notes)) between 1 and 300),
    constraint ck_replacement_fulfilled check ((status = 'FULFILLED') = (fulfilled_at is not null)),
    constraint ck_replacement_cancelled check ((status = 'CANCELLED') = (cancelled_at is not null)
        and (status = 'CANCELLED') = (cancel_reason is not null)
        and (cancel_reason is null or length(btrim(cancel_reason)) between 1 and 200)),
    constraint uq_replacement_tenant_id unique (id, tenant_id),
    constraint uq_replacement_doc_no unique (tenant_id, branch_id, fy_id, doc_no)
);
create unique index ux_replacement_idempotency on replacement (tenant_id, idempotency_key) where idempotency_key is not null;
create index ix_replacement_list on replacement (tenant_id, doc_date desc, id desc);
create index ix_replacement_customer on replacement (tenant_id, customer_id, status);

create table replacement_line (
    id             uuid          primary key,
    tenant_id      uuid          not null references tenant (id),
    replacement_id uuid          not null,
    line_no        integer       not null,
    return_line_id uuid          not null,
    item_id        uuid          not null references item (id),
    item_name      varchar(200)  not null,
    qty_due        numeric(18,4) not null,
    qty_replaced   numeric(18,4) not null default 0,
    created_at     timestamptz   not null,
    created_by     uuid,
    updated_at     timestamptz   not null,
    updated_by     uuid,
    version        bigint        not null default 0,
    constraint fk_replacement_line_replacement foreign key (replacement_id, tenant_id) references replacement (id, tenant_id),
    constraint fk_replacement_line_return_line foreign key (return_line_id, tenant_id) references sales_return_line (id, tenant_id),
    constraint ck_replacement_line_no check (line_no >= 1),
    constraint ck_replacement_line_name check (length(btrim(item_name)) between 1 and 200),
    constraint ck_replacement_line_qty check (qty_due > 0 and qty_due < 1000000000 and qty_replaced >= 0 and qty_replaced <= qty_due),
    constraint uq_replacement_line_tenant_id unique (id, tenant_id),
    constraint uq_replacement_line_no unique (replacement_id, line_no),
    constraint uq_replacement_line_return unique (replacement_id, return_line_id)
);
create index ix_replacement_line_return on replacement_line (tenant_id, return_line_id);

create table replacement_supply (
    id             uuid          primary key,
    tenant_id      uuid          not null references tenant (id),
    replacement_id uuid          not null,
    line_id        uuid          not null,
    invoice_id     uuid          not null,
    qty            numeric(18,4) not null,
    supplied_on    date          not null,
    recorded_by    uuid          not null,
    created_at     timestamptz   not null,
    created_by     uuid,
    updated_at     timestamptz   not null,
    updated_by     uuid,
    version        bigint        not null default 0,
    constraint fk_replacement_supply_replacement foreign key (replacement_id, tenant_id) references replacement (id, tenant_id),
    constraint fk_replacement_supply_line foreign key (line_id, tenant_id) references replacement_line (id, tenant_id),
    constraint fk_replacement_supply_invoice foreign key (invoice_id, tenant_id) references sales_invoice (id, tenant_id),
    constraint ck_replacement_supply_qty check (qty > 0 and qty < 1000000000)
);
create index ix_replacement_supply_replacement on replacement_supply (tenant_id, replacement_id);
create index ix_replacement_supply_invoice on replacement_supply (tenant_id, invoice_id);

alter table replacement enable row level security;
alter table replacement_line enable row level security;
alter table replacement_supply enable row level security;
create policy tenant_isolation on replacement using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
create policy tenant_isolation on replacement_line using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
create policy tenant_isolation on replacement_supply using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('returns.replacement.view', 'See replacements owed for returned goods and what has been supplied'),
    ('returns.replacement.manage', 'Promise replacement goods for a return, record the invoice they went out on, and cancel a replacement');
insert into role_permission (role, permission_code) values
    ('OWNER', 'returns.replacement.view'), ('OWNER', 'returns.replacement.manage'),
    ('BRANCH_MANAGER', 'returns.replacement.view'), ('BRANCH_MANAGER', 'returns.replacement.manage'),
    ('INVENTORY_MANAGER', 'returns.replacement.view'), ('INVENTORY_MANAGER', 'returns.replacement.manage');
