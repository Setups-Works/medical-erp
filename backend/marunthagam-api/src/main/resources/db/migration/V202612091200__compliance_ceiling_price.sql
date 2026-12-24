-- compliance: NPPA / DPCO ceiling prices (/compliance/ceiling-prices, CMP-12). The pharmacy records, per medicine, the
-- ceiling price of a notification with the period it applies to; the MRP check report compares the MRP of batches in
-- stock with it. NO statutory price is seeded: the table starts empty and every row is typed in by the pharmacy from an
-- NPPA notification (number and date are required). MENO neither supplies nor updates ceiling prices.
--
-- RULES NOT CONFIRMED (R-21 in RESEARCHED_ANSWERS.md, RULES_TO_CONFIRM.md, CALCULATIONS.md section 19). The developer
-- chose to build the table and the advisory check now; Prakalya to confirm every point:
--   * ceiling_price is per the medicine's pack, excluding GST, in the same unit as batch.mrp (not per tablet or ml);
--   * the check is advisory (warn only): nothing blocks a purchase or a sale yet;
--   * one medicine has at most one ceiling on any day (the period may be open-ended);
--   * a saved entry keeps its medicine, price, start date and notification: it can only be ended (valid_to), never
--     edited or deleted. A new notification = end the old entry, add a new one (same pattern as hsn_tax).
-- An exclusion constraint on a daterange would need btree_gist, which no migration here enables (see free_qty_scheme),
-- so a trigger checks the overlap under a per-medicine advisory lock, as free_qty_scheme does.

create table compliance_ceiling_price (
    id                 uuid          primary key,
    tenant_id          uuid          not null references tenant (id),
    item_id            uuid          not null,
    ceiling_price      numeric(18,4) not null,
    valid_from         date          not null,
    valid_to           date,
    notification_no    varchar(100)  not null,
    notification_date  date          not null,
    note               varchar(300),
    -- A retried create (same Idempotency-Key) returns the first entry instead of a second one.
    idempotency_key    uuid,
    created_at         timestamptz   not null,
    created_by         uuid,
    updated_at         timestamptz   not null,
    updated_by         uuid,
    version            bigint        not null default 0,
    constraint fk_ceiling_price_item foreign key (item_id, tenant_id) references item (id, tenant_id),
    constraint ck_ceiling_price_price check (ceiling_price > 0 and ceiling_price < 10000000000),
    constraint ck_ceiling_price_period check (valid_to is null or valid_to >= valid_from),
    constraint ck_ceiling_price_notification_no check (notification_no = btrim(notification_no)
        and length(notification_no) between 1 and 100 and notification_no !~ '[[:cntrl:]]'),
    constraint ck_ceiling_price_note check (note is null
        or (note = btrim(note) and length(note) between 1 and 300 and note !~ '[[:cntrl:]]')),
    constraint uq_ceiling_price_tenant_id unique (id, tenant_id),
    constraint uq_ceiling_price_start unique (tenant_id, item_id, valid_from)
);

create index ix_ceiling_price_tenant_item on compliance_ceiling_price (tenant_id, item_id, valid_from desc);
create index ix_ceiling_price_tenant_from on compliance_ceiling_price (tenant_id, valid_from desc, id);
create unique index ux_ceiling_price_idempotency on compliance_ceiling_price (tenant_id, idempotency_key)
    where idempotency_key is not null;

-- Immutability backstop (the service refuses first with a friendly error): only valid_to, audit columns and version may
-- change on a saved entry, and valid_to can only be set once.
create function compliance_ceiling_price_immutable() returns trigger language plpgsql as $$
begin
    if new.tenant_id <> old.tenant_id or new.item_id <> old.item_id or new.ceiling_price <> old.ceiling_price
       or new.valid_from <> old.valid_from or new.notification_no <> old.notification_no
       or new.notification_date <> old.notification_date or new.note is distinct from old.note
       or new.idempotency_key is distinct from old.idempotency_key
       or (old.valid_to is not null and new.valid_to is distinct from old.valid_to) then
        raise exception 'compliance_ceiling_price: a saved entry can only be ended, never edited'
            using errcode = 'check_violation';
    end if;
    return new;
end $$;
create trigger trg_ceiling_price_immutable before update on compliance_ceiling_price
    for each row execute function compliance_ceiling_price_immutable();

create function compliance_ceiling_price_no_delete() returns trigger language plpgsql as $$
begin
    raise exception 'compliance_ceiling_price: a saved entry is never deleted' using errcode = 'check_violation';
end $$;
create trigger trg_ceiling_price_no_delete before delete on compliance_ceiling_price
    for each row execute function compliance_ceiling_price_no_delete();

create function compliance_ceiling_price_no_overlap() returns trigger language plpgsql as $$
begin
    perform pg_advisory_xact_lock(hashtextextended('compliance_ceiling_price:' || new.tenant_id::text || ':'
        || new.item_id::text, 0));
    if exists (
        select 1 from compliance_ceiling_price c
         where c.tenant_id = new.tenant_id and c.item_id = new.item_id and c.id <> new.id
           and c.valid_from <= coalesce(new.valid_to, 'infinity'::date)
           and new.valid_from <= coalesce(c.valid_to, 'infinity'::date)) then
        raise exception 'compliance_ceiling_price overlaps another entry of this medicine'
            using errcode = 'exclusion_violation', constraint = 'ex_ceiling_price_overlap';
    end if;
    return new;
end $$;
create trigger trg_ceiling_price_no_overlap before insert or update on compliance_ceiling_price
    for each row execute function compliance_ceiling_price_no_overlap();

alter table compliance_ceiling_price enable row level security;
create policy tenant_isolation on compliance_ceiling_price using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

-- Permissions (ADR-0014). PAGES.md: OW PH AU. There is no auditor role yet, so the owner and the pharmacist get both;
-- an auditor role (read-only) comes with the later roles.
insert into permission (code, description) values
    ('compliance.ceiling.view', 'See NPPA ceiling prices and the MRP check'),
    ('compliance.ceiling.manage', 'Record and end NPPA ceiling prices');
insert into role_permission (role, permission_code) values
    ('OWNER', 'compliance.ceiling.view'),
    ('OWNER', 'compliance.ceiling.manage'),
    ('PHARMACIST', 'compliance.ceiling.view'),
    ('PHARMACIST', 'compliance.ceiling.manage');
