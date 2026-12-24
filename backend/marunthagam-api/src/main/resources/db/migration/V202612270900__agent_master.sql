-- PTY-28: agent master, the agent and commission % on a wholesale customer, and agent commission vouchers.
-- An agent is an outside commission agent; salesmen stay in their own master (DOC-04). Agents are never deleted.

create table agent (
    id                  uuid          primary key,
    tenant_id           uuid          not null references tenant (id),
    code                varchar(10)   not null,
    name                varchar(100)  not null,
    mobile              varchar(16),
    email               varchar(254),
    pan                 varchar(10),
    gstin               varchar(15),
    commission_percent  numeric(5,2),
    is_active           boolean       not null default true,
    created_at          timestamptz   not null,
    created_by          uuid,
    updated_at          timestamptz   not null,
    updated_by          uuid,
    version             bigint        not null default 0,
    constraint ck_agent_code check (code ~ '^[A-Z0-9]{1,10}$'),
    constraint ck_agent_name check (name = btrim(name) and char_length(name) >= 1 and name !~ '[[:cntrl:]]'),
    constraint ck_agent_mobile check (mobile is null or mobile ~ '^\+91[6-9][0-9]{9}$'),
    constraint ck_agent_email check (email is null or (email = lower(btrim(email)) and email ~ '^[^@\s]+@[^@\s]+$')),
    constraint ck_agent_pan check (pan is null or pan ~ '^[A-Z]{5}[0-9]{4}[A-Z]$'),
    constraint ck_agent_gstin check (gstin is null or gstin ~ '^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$'),
    constraint ck_agent_gstin_pan check (gstin is null or pan is null or substr(gstin, 3, 10) = pan),
    constraint ck_agent_commission check (commission_percent is null or commission_percent between 0 and 100),
    constraint uq_agent_code unique (tenant_id, code),
    constraint uq_agent_tenant_id unique (tenant_id, id)
);
create unique index ux_agent_name on agent (tenant_id, lower(regexp_replace(btrim(name), '\s+', ' ', 'g')));

alter table agent enable row level security;
create policy tenant_isolation on agent using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- The customer's agent, and a commission % of their own for this customer (empty = the master's).
alter table customer_sales_setup
    add column agent_id uuid,
    add column agent_commission_percent numeric(5,2),
    add column salesman_commission_percent numeric(5,2),
    add constraint fk_customer_sales_setup_agent foreign key (tenant_id, agent_id) references agent (tenant_id, id),
    add constraint ck_customer_sales_setup_agent_pct check (agent_commission_percent is null
        or (agent_id is not null and agent_commission_percent between 0 and 100)),
    add constraint ck_customer_sales_setup_salesman_pct check (salesman_commission_percent is null
        or (salesman_id is not null and salesman_commission_percent between 0 and 100));
create index ix_customer_sales_setup_agent on customer_sales_setup (tenant_id, agent_id) where agent_id is not null;

alter table commission_voucher
    add column agent_id uuid,
    add constraint fk_commission_voucher_agent foreign key (tenant_id, agent_id) references agent (tenant_id, id),
    add constraint ck_commission_voucher_agent check (agent_id is null or payee_type = 'AGENT');
