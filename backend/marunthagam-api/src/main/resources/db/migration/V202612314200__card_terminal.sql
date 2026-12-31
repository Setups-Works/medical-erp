-- Card machines of a branch (ADM-02), so a card payment on a counter bill can say which machine took it and the shift
-- report can be checked against each machine's settlement slip. The machine's own ID only: never a card number (the ID is
-- too short to hold one).
create table card_terminal (
    id            uuid         primary key,
    tenant_id     uuid         not null references tenant (id),
    branch_id     uuid         not null,
    name          varchar(40)  not null,
    provider      varchar(60),
    terminal_code varchar(12),
    is_active     boolean      not null default true,
    created_at    timestamptz  not null,
    created_by    uuid,
    updated_at    timestamptz  not null,
    updated_by    uuid,
    version       bigint       not null default 0,
    constraint fk_card_terminal_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint uq_card_terminal_id_branch unique (id, tenant_id, branch_id),
    constraint ck_card_terminal_name check (name = btrim(name) and name <> ''),
    constraint ck_card_terminal_provider check (provider is null or (provider = btrim(provider) and provider <> '')),
    constraint ck_card_terminal_code check (terminal_code is null or terminal_code ~ '^[A-Z0-9]{4,12}$')
);
create unique index uq_card_terminal_name on card_terminal (tenant_id, branch_id, lower(name));
create unique index uq_card_terminal_code on card_terminal (tenant_id, terminal_code) where terminal_code is not null;
alter table card_terminal enable row level security;
create policy tenant_isolation on card_terminal
    using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- Only a card payment names a machine, and only one of the bill's own branch.
alter table sales_payment add column terminal_id uuid;
alter table sales_payment add constraint fk_sales_payment_terminal foreign key (terminal_id, tenant_id, branch_id)
    references card_terminal (id, tenant_id, branch_id);
alter table sales_payment add constraint ck_sales_payment_terminal check (terminal_id is null or tender = 'CARD');
