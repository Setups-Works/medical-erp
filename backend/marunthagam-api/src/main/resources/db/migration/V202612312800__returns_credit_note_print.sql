-- Print and reprint a sales credit note (RET-02): one insert-only row per print. Copy 1 is the original, copy 2 onwards
-- is a duplicate copy, the same rule as a sales invoice (V202612191200).
create table sales_credit_note_print_log (
    id              uuid        primary key,
    tenant_id       uuid        not null references tenant (id),
    credit_note_id  uuid        not null,
    copy_no         integer     not null,
    printed_by      uuid,
    printed_at      timestamptz not null,
    idempotency_key uuid,
    created_at      timestamptz not null,
    created_by      uuid,
    constraint fk_credit_note_print_log_note foreign key (credit_note_id, tenant_id) references sales_credit_note (id, tenant_id),
    constraint ck_credit_note_print_log_copy check (copy_no >= 1),
    constraint uq_credit_note_print_log_copy unique (tenant_id, credit_note_id, copy_no)
);
-- A retried request returns the copy it already made instead of counting another one.
create unique index ux_credit_note_print_log_key on sales_credit_note_print_log (tenant_id, printed_by, idempotency_key)
    where idempotency_key is not null;

create function sales_credit_note_print_log_insert_only() returns trigger language plpgsql as $$
begin
    raise exception 'sales_credit_note_print_log is insert-only: a print can not be changed or removed' using errcode = 'check_violation';
end $$;
create trigger trg_sales_credit_note_print_log_no_change before update or delete on sales_credit_note_print_log
    for each row execute function sales_credit_note_print_log_insert_only();

alter table sales_credit_note_print_log enable row level security;
create policy tenant_isolation on sales_credit_note_print_log
    using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('returns.creditnote.print', 'Print and reprint credit notes given to customers');
insert into role_permission (role, permission_code) values
    ('OWNER', 'returns.creditnote.print'),
    ('BRANCH_MANAGER', 'returns.creditnote.print'),
    ('ACCOUNTANT', 'returns.creditnote.print');
