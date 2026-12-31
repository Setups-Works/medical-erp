-- payment: cheque management (ACC-16). Cheque books per bank account of the business, the leaves of each book (unused, issued, cleared, cancelled, void), the print
-- formats of cheque leaves (where the date, payee, amount in words and figures and the account-payee crossing sit on the leaf, in mm) and the register of issued cheques.
-- The platform seeds two layouts (system_cheque_format) that a business gets as its own on first use and may change or add to: banks print their leaves differently,
-- so a layout is configuration. ⚠ The seeded layouts are generic starting points (RESEARCHED_ANSWERS.md, confidence C); the business checks a test print on its own leaf.
create table system_cheque_format (
    code        varchar(20) primary key,
    name        varchar(80) not null,
    width_mm    numeric(6,2) not null,
    height_mm   numeric(6,2) not null,
    date_x      numeric(6,2) not null, date_y numeric(6,2) not null,
    payee_x     numeric(6,2) not null, payee_y numeric(6,2) not null,
    words_x     numeric(6,2) not null, words_y numeric(6,2) not null,
    amount_x    numeric(6,2) not null, amount_y numeric(6,2) not null,
    crossing_x  numeric(6,2) not null, crossing_y numeric(6,2) not null,
    date_format varchar(12) not null,
    sort_order  integer     not null
);
insert into system_cheque_format values
    ('STANDARD', 'Standard leaf, 203 x 89 mm', 203.00, 89.00, 150.00, 10.00, 30.00, 28.00, 30.00, 40.00, 150.00, 38.00, 20.00, 8.00, 'DDMMYYYY', 1),
    ('COMPACT', 'Compact leaf, 178 x 76 mm', 178.00, 76.00, 130.00, 9.00, 26.00, 24.00, 26.00, 34.00, 130.00, 33.00, 18.00, 7.00, 'DDMMYYYY', 2);

create table cheque_format (
    id          uuid          primary key,
    tenant_id   uuid          not null references tenant (id),
    name        varchar(80)   not null,
    width_mm    numeric(6,2)  not null,
    height_mm   numeric(6,2)  not null,
    date_x      numeric(6,2)  not null, date_y numeric(6,2) not null,
    payee_x     numeric(6,2)  not null, payee_y numeric(6,2) not null,
    words_x     numeric(6,2)  not null, words_y numeric(6,2) not null,
    amount_x    numeric(6,2)  not null, amount_y numeric(6,2) not null,
    crossing_x  numeric(6,2)  not null, crossing_y numeric(6,2) not null,
    date_format varchar(12)   not null,
    is_active   boolean       not null default true,
    created_at  timestamptz   not null, created_by uuid,
    updated_at  timestamptz   not null, updated_by uuid,
    version     bigint        not null default 0,
    constraint ck_cheque_format_name check (name = btrim(name) and char_length(name) between 1 and 80 and name !~ '[[:cntrl:]]'),
    constraint ck_cheque_format_size check (width_mm between 50 and 400 and height_mm between 30 and 200),
    constraint ck_cheque_format_positions check (date_x >= 0 and date_y >= 0 and payee_x >= 0 and payee_y >= 0 and words_x >= 0 and words_y >= 0 and amount_x >= 0 and amount_y >= 0 and crossing_x >= 0 and crossing_y >= 0
        and date_x <= width_mm and payee_x <= width_mm and words_x <= width_mm and amount_x <= width_mm and crossing_x <= width_mm
        and date_y <= height_mm and payee_y <= height_mm and words_y <= height_mm and amount_y <= height_mm and crossing_y <= height_mm),
    constraint ck_cheque_format_date check (date_format in ('DDMMYYYY', 'DD-MM-YYYY', 'DD/MM/YYYY')),
    constraint uq_cheque_format_tenant_id unique (id, tenant_id)
);
create unique index ux_cheque_format_name on cheque_format (tenant_id, lower(name));

create table cheque_book (
    id              uuid        primary key,
    tenant_id       uuid        not null references tenant (id),
    bank_account_id uuid        not null,
    format_id       uuid        not null,
    from_no         integer     not null,
    to_no           integer     not null,
    digits          integer     not null,
    status          varchar(10) not null default 'ACTIVE',
    created_at      timestamptz not null, created_by uuid,
    updated_at      timestamptz not null, updated_by uuid,
    version         bigint      not null default 0,
    constraint fk_cheque_book_bank foreign key (bank_account_id) references bank_account (id),
    constraint fk_cheque_book_format foreign key (format_id, tenant_id) references cheque_format (id, tenant_id),
    constraint ck_cheque_book_range check (from_no >= 1 and to_no >= from_no and to_no <= 999999999),
    constraint ck_cheque_book_digits check (digits between 6 and 9 and to_no < power(10, digits)),
    constraint ck_cheque_book_status check (status in ('ACTIVE', 'CLOSED')),
    constraint uq_cheque_book_tenant_id unique (id, tenant_id)
);
create index ix_cheque_book_bank on cheque_book (tenant_id, bank_account_id, from_no);

create table cheque_leaf (
    id                  uuid          primary key,
    tenant_id           uuid          not null references tenant (id),
    book_id             uuid          not null,
    leaf_no             integer       not null,
    status              varchar(10)   not null default 'UNUSED',
    payee               varchar(100),
    amount              numeric(18,4),
    cheque_date         date,
    supplier_payment_id uuid,
    memo                varchar(200),
    reason              varchar(200),
    idempotency_key     uuid,
    issued_at           timestamptz,
    cleared_at          timestamptz,
    closed_at           timestamptz,
    created_at          timestamptz   not null, created_by uuid,
    updated_at          timestamptz   not null, updated_by uuid,
    version             bigint        not null default 0,
    constraint fk_cheque_leaf_book foreign key (book_id, tenant_id) references cheque_book (id, tenant_id),
    constraint ck_cheque_leaf_status check (status in ('UNUSED', 'ISSUED', 'CLEARED', 'CANCELLED', 'VOID')),
    constraint ck_cheque_leaf_issued check ((status in ('ISSUED', 'CLEARED', 'CANCELLED')) = (payee is not null and amount is not null and cheque_date is not null and issued_at is not null)),
    constraint ck_cheque_leaf_amount check (amount is null or (amount > 0 and amount < 10000000000000)),
    constraint ck_cheque_leaf_reason check ((status in ('CANCELLED', 'VOID')) = (reason is not null)),
    constraint ck_cheque_leaf_cleared check ((status = 'CLEARED') = (cleared_at is not null)),
    constraint uq_cheque_leaf unique (book_id, leaf_no)
);
create unique index ux_cheque_leaf_idempotency on cheque_leaf (tenant_id, idempotency_key) where idempotency_key is not null;
create unique index ux_cheque_leaf_payment on cheque_leaf (tenant_id, supplier_payment_id) where supplier_payment_id is not null and status in ('ISSUED', 'CLEARED');
create index ix_cheque_leaf_register on cheque_leaf (tenant_id, cheque_date desc, id) where status <> 'UNUSED';

alter table cheque_format enable row level security;
create policy tenant_isolation on cheque_format using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table cheque_book enable row level security;
create policy tenant_isolation on cheque_book using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table cheque_leaf enable row level security;
create policy tenant_isolation on cheque_leaf using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('payment.cheque.view', 'See cheque books, the issued-cheque register and cheque formats'),
    ('payment.cheque.manage', 'Add cheque books and formats, issue, print, clear, cancel and void cheque leaves');
insert into role_permission (role, permission_code) values
    ('OWNER', 'payment.cheque.view'), ('OWNER', 'payment.cheque.manage'),
    ('ACCOUNTANT', 'payment.cheque.view'), ('ACCOUNTANT', 'payment.cheque.manage');

alter table cheque_leaf add constraint fk_cheque_leaf_payment foreign key (supplier_payment_id, tenant_id) references supplier_payment (id, tenant_id);
