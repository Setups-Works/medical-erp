-- sales: counter closing (POS-14, /sales/counter-closing). A shift is one cash-drawer session at a branch counter: opened with a float,
-- closed with a count of the cash by denomination. Expected cash = the opening float + the cash kept from the bills posted in the shift
-- (bill total less what was paid by UPI, card, wallet or credit; the change is already out of it). The difference (counted - expected) is kept,
-- and a note is required when there is one. The closing figures (bills, sales, per tender, expected) are a snapshot: a posted bill is never
-- re-read into a closed shift. One OPEN shift per branch. Denominations are a configuration list (lookup_option `cash_denomination`, code = the
-- value in rupees) that a tenant can extend; nothing about them is in code. Builder's rules (RESEARCHED_ANSWERS.md, confidence C).
insert into lookup_option (list_code, code, label, sort_order) values
    ('cash_denomination', '500', 'Rs 500', 1),
    ('cash_denomination', '200', 'Rs 200', 2),
    ('cash_denomination', '100', 'Rs 100', 3),
    ('cash_denomination', '50', 'Rs 50', 4),
    ('cash_denomination', '20', 'Rs 20', 5),
    ('cash_denomination', '10', 'Rs 10', 6),
    ('cash_denomination', '5', 'Rs 5', 7),
    ('cash_denomination', '2', 'Rs 2', 8),
    ('cash_denomination', '1', 'Rs 1', 9),
    ('cash_denomination', '2000', 'Rs 2000 (withdrawn from circulation, still legal tender)', 10);

create table cash_shift (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    branch_id       uuid          not null references branch (id),
    status          varchar(8)    not null default 'OPEN',
    opened_at       timestamptz   not null,
    opened_by       uuid          not null,
    opening_float   numeric(18,4) not null,
    closed_at       timestamptz,
    closed_by       uuid,
    bills_count     integer,
    sales_total     numeric(18,4),
    expected_cash   numeric(18,4),
    counted_cash    numeric(18,4),
    variance        numeric(18,4),
    close_note      varchar(200),
    idempotency_key uuid,
    created_at      timestamptz   not null,
    created_by      uuid,
    updated_at      timestamptz   not null,
    updated_by      uuid,
    version         bigint        not null default 0,
    constraint uq_cash_shift_id_tenant unique (id, tenant_id),
    constraint ck_cash_shift_status check (status in ('OPEN', 'CLOSED')),
    constraint ck_cash_shift_float check (opening_float >= 0 and opening_float < 100000000),
    constraint ck_cash_shift_closed check ((status = 'CLOSED') = (closed_at is not null and closed_by is not null and counted_cash is not null and expected_cash is not null and variance is not null
        and bills_count is not null and sales_total is not null)),
    constraint ck_cash_shift_period check (closed_at is null or closed_at >= opened_at),
    constraint ck_cash_shift_note check (close_note is null or (close_note = btrim(close_note) and char_length(close_note) between 3 and 200 and close_note !~ '[[:cntrl:]]')),
    constraint ck_cash_shift_variance_note check (variance is null or variance = 0 or close_note is not null)
);
create unique index ux_cash_shift_one_open on cash_shift (tenant_id, branch_id) where status = 'OPEN';
create unique index ux_cash_shift_idem on cash_shift (tenant_id, idempotency_key) where idempotency_key is not null;
create index ix_cash_shift_list on cash_shift (tenant_id, branch_id, opened_at desc);

create table cash_shift_count (
    id            uuid          primary key,
    tenant_id     uuid          not null references tenant (id),
    shift_id      uuid          not null,
    denomination  integer       not null,
    notes_count   integer       not null,
    amount        numeric(18,4) not null,
    constraint fk_cash_shift_count_shift foreign key (shift_id, tenant_id) references cash_shift (id, tenant_id),
    constraint uq_cash_shift_count unique (shift_id, denomination),
    constraint ck_cash_shift_count check (denomination > 0 and notes_count >= 0 and notes_count <= 1000000 and amount = denomination * notes_count)
);

create table cash_shift_tender (
    id        uuid          primary key,
    tenant_id uuid          not null references tenant (id),
    shift_id  uuid          not null,
    tender    varchar(10)   not null,
    amount    numeric(18,4) not null,
    constraint fk_cash_shift_tender_shift foreign key (shift_id, tenant_id) references cash_shift (id, tenant_id),
    constraint uq_cash_shift_tender unique (shift_id, tender),
    constraint ck_cash_shift_tender check (amount >= 0)
);

alter table cash_shift enable row level security;
create policy tenant_isolation on cash_shift using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table cash_shift_count enable row level security;
create policy tenant_isolation on cash_shift_count using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table cash_shift_tender enable row level security;
create policy tenant_isolation on cash_shift_tender using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('sales.shift.view', 'See counter shifts and the day-end report'),
    ('sales.shift.manage', 'Open and close a counter shift');
insert into role_permission (role, permission_code)
select r.role, p.code from (values ('OWNER'), ('BRANCH_MANAGER'), ('BILLING_OPERATOR')) as r(role),
       (values ('sales.shift.view'), ('sales.shift.manage')) as p(code);
