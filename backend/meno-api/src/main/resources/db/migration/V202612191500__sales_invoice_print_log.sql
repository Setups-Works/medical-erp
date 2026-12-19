-- Bill reprint (/sales/invoices/{id}/print, POS-20 / POS-10 / POS-25 / POS-27, Hub BE #1354).
-- 1. sales_print_log: one insert-only row per print. copy_no 1 is the original; every later row is a "Duplicate copy"
--    (POS-27), so the printed marking, the count, who and when all come from this table and can't be edited.
-- 2. sales_invoice.verify_token: the unguessable key in the invoice QR (POS-25). Set the first time the invoice is
--    printed (32 hex characters = a random UUID without dashes), unique across businesses because the public
--    verification page finds the invoice by it alone. The page shows number, date, total, status and shop; no
--    customer, patient or medicine data.
-- 3. permission sales.invoice.print for the page's roles (OW BM PH BO).

alter table sales_invoice add column verify_token varchar(32);
alter table sales_invoice add constraint ck_sales_invoice_verify_token
    check (verify_token is null or verify_token ~ '^[0-9a-f]{32}$');
-- Not tenant-leading on purpose: the public page has no tenant, the token is the key.
create unique index ux_sales_invoice_verify_token on sales_invoice (verify_token) where verify_token is not null;

create table sales_print_log (
    id uuid primary key,
    tenant_id uuid not null references tenant(id),
    branch_id uuid not null,
    invoice_id uuid not null,
    copy_no integer not null,
    template varchar(30) not null,
    printed_by uuid,
    printed_at timestamptz not null,
    idempotency_key uuid,
    created_at timestamptz not null,
    created_by uuid,
    updated_at timestamptz not null,
    updated_by uuid,
    version bigint not null default 0,
    constraint fk_sales_print_log_invoice foreign key (invoice_id) references sales_invoice(id),
    constraint ck_sales_print_log_copy check (copy_no >= 1),
    constraint ck_sales_print_log_template check (template in ('THERMAL_2', 'THERMAL_3', 'A4', 'A5')),
    constraint uq_sales_print_log_copy unique (tenant_id, invoice_id, copy_no)
);
create index ix_sales_print_log_invoice on sales_print_log (tenant_id, invoice_id, copy_no);
-- One print per (person, key): a retried request returns the same copy instead of counting a second reprint.
create unique index ux_sales_print_log_idempotency on sales_print_log (tenant_id, printed_by, idempotency_key)
    where idempotency_key is not null;

create function sales_print_log_insert_only() returns trigger language plpgsql as $$
begin
    raise exception 'sales_print_log is insert-only: a print can not be changed or removed' using errcode = 'check_violation';
end $$;
create trigger trg_sales_print_log_no_change before update or delete on sales_print_log
    for each row execute function sales_print_log_insert_only();

alter table sales_print_log enable row level security;
create policy tenant_isolation on sales_print_log
    using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('sales.invoice.print', 'Print and reprint sales invoices');
insert into role_permission (role, permission_code) values
    ('OWNER', 'sales.invoice.print'),
    ('BRANCH_MANAGER', 'sales.invoice.print'),
    ('PHARMACIST', 'sales.invoice.print'),
    ('BILLING_OPERATOR', 'sales.invoice.print');

-- 4. Print layouts for every business. V202612191200 seeded the four layouts only for the tenants that existed that
--    day, so a business signed up later had none and could neither choose a layout nor print. A trigger gives each new
--    tenant the four platform layouts, and the insert below repairs the ones that were missed.
create function sales_seed_print_templates() returns trigger
    language plpgsql
    security definer
    set search_path = public, pg_temp
as $$
begin
    insert into sales_print_template (id, tenant_id, code, name, paper_size, active, created_at, updated_at)
    select gen_random_uuid(), new.id, v.code, v.name, v.paper_size, true, clock_timestamp(), clock_timestamp()
      from (values ('THERMAL_2', 'Thermal 2 inch', '58_MM'), ('THERMAL_3', 'Thermal 3 inch', '80_MM'),
                   ('A4', 'A4 invoice', 'A4'), ('A5', 'A5 invoice', 'A5')) as v(code, name, paper_size)
    on conflict (tenant_id, code) do nothing;
    return new;
end $$;
create trigger trg_tenant_seed_print_templates after insert on tenant
    for each row execute function sales_seed_print_templates();

insert into sales_print_template (id, tenant_id, code, name, paper_size, active, created_at, updated_at)
select gen_random_uuid(), t.id, v.code, v.name, v.paper_size, true, clock_timestamp(), clock_timestamp()
  from tenant t
 cross join (values ('THERMAL_2', 'Thermal 2 inch', '58_MM'), ('THERMAL_3', 'Thermal 3 inch', '80_MM'),
                    ('A4', 'A4 invoice', 'A4'), ('A5', 'A5 invoice', 'A5')) as v(code, name, paper_size)
on conflict (tenant_id, code) do nothing;
