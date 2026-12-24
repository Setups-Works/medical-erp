-- purchase: distributor rate contracts / terms of trade (PTY-14, /purchase/invoices/new). One row = what a supplier
-- agreed for one medicine between two dates: rate (PTR before GST), discount %, a free-quantity scheme and credit days.
-- Purchase entry compares each line with the contract valid on the invoice date and flags deviations; it never blocks.
-- Extends supplier_item_rate (PTY-11), which stays the undated agreed rate.
create table supplier_rate_contract (
    id            uuid          primary key,
    tenant_id     uuid          not null references tenant (id),
    party_id      uuid          not null,
    item_id       uuid          not null references item (id),
    agreed_rate   numeric(18,4),
    discount_pct  numeric(7,4)  not null default 0,
    scheme_buy    numeric(14,3),
    scheme_free   numeric(14,3),
    credit_days   integer,
    valid_from    date          not null,
    valid_to      date,
    notes         varchar(200),
    created_at    timestamptz   not null,
    created_by    uuid,
    updated_at    timestamptz   not null,
    updated_by    uuid,
    version       bigint        not null default 0,
    constraint fk_rate_contract_party foreign key (party_id, tenant_id) references party (id, tenant_id),
    constraint ck_rate_contract_rate check (agreed_rate is null or (agreed_rate > 0 and agreed_rate < 10000000000)),
    constraint ck_rate_contract_discount check (discount_pct between 0 and 100),
    constraint ck_rate_contract_scheme check ((scheme_buy is null and scheme_free is null)
        or (scheme_buy > 0 and scheme_buy < 100000 and scheme_free > 0 and scheme_free < 100000)),
    constraint ck_rate_contract_credit check (credit_days is null or credit_days between 0 and 365),
    constraint ck_rate_contract_dates check (valid_to is null or valid_to >= valid_from),
    constraint ck_rate_contract_notes check (notes is null or length(btrim(notes)) between 1 and 200),
    -- A contract that agrees nothing is not a contract.
    constraint ck_rate_contract_terms check (agreed_rate is not null or discount_pct > 0 or scheme_buy is not null
        or credit_days is not null)
);
create index ix_rate_contract_lookup on supplier_rate_contract (tenant_id, party_id, item_id, valid_from);

alter table supplier_rate_contract enable row level security;
create policy tenant_isolation on supplier_rate_contract using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('purchase.ratecontract.view', 'See distributor rate contracts'),
    ('purchase.ratecontract.manage', 'Add, change and remove distributor rate contracts');
insert into role_permission (role, permission_code) values
    ('OWNER', 'purchase.ratecontract.view'), ('OWNER', 'purchase.ratecontract.manage'),
    ('INVENTORY_MANAGER', 'purchase.ratecontract.view'), ('INVENTORY_MANAGER', 'purchase.ratecontract.manage'),
    ('BRANCH_MANAGER', 'purchase.ratecontract.view'), ('ACCOUNTANT', 'purchase.ratecontract.view');
