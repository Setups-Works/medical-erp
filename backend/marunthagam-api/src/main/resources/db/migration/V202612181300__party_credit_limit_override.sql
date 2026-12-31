-- party: customer credit limit and credit days enforcement with override approval (PTY-07, /wholesale/credit).
-- The limit and the days already live on party (credit_limit, credit_days); this page only adds the change path with a
-- reason (audited) and the override. No column of party changes.
--
-- credit_override: a manager's time-boxed permission to bill ONE bill above the customer's limit. Mine (Prakalya to
-- confirm): the override covers a single bill of up to `amount` rupees, is valid until `valid_until` (the database
-- clock decides, never the browser's) and is used up by the bill that consumes it. One ACTIVE override per customer.
-- It never lifts anything but the credit-limit rule. Rows are never edited: the trigger lets an ACTIVE row
-- become USED, REVOKED or EXPIRED once, and nothing else changes. Expiry is derived: an ACTIVE row past valid_until
-- counts as expired for every reader and is marked EXPIRED the next time that customer is granted an override.
--
-- Access: party.credit.manage (set limit and days) and credit.override.grant (grant and revoke an override) for OWNER
-- and ACCOUNTANT. PAGES.md also lists WM (wholesale manager) but no such role exists, so none is granted.

create table credit_override (
    id               uuid          primary key,
    tenant_id        uuid          not null references tenant (id),
    party_id         uuid          not null,
    amount           numeric(18,4) not null,
    remaining        numeric(18,4) not null,
    valid_until      timestamptz   not null,
    reason           varchar(200)  not null,
    status           varchar(10)   not null default 'ACTIVE',
    granted_by       uuid          not null references app_user (id),
    granted_at       timestamptz   not null,
    revoked_by       uuid          references app_user (id),
    revoked_at       timestamptz,
    used_at          timestamptz,
    used_document_id uuid,
    used_amount      numeric(18,4),
    created_at       timestamptz   not null,
    created_by       uuid,
    updated_at       timestamptz   not null,
    updated_by       uuid,
    version          bigint        not null default 0,
    constraint fk_credit_override_party foreign key (party_id, tenant_id) references party (id, tenant_id),
    constraint ck_credit_override_status check (status in ('ACTIVE', 'USED', 'REVOKED', 'EXPIRED')),
    constraint ck_credit_override_amount check (amount > 0 and amount < 10000000000000),
    constraint ck_credit_override_remaining check (
        (status = 'ACTIVE' and remaining = amount) or (status <> 'ACTIVE' and remaining = 0)),
    constraint ck_credit_override_window check (valid_until > granted_at),
    constraint ck_credit_override_reason check (reason = btrim(reason) and char_length(reason) between 3 and 200
        and reason !~ '[[:cntrl:]]'),
    constraint ck_credit_override_used check (
        (status = 'USED') = (used_at is not null) and (status = 'USED') = (used_amount is not null)
        and (used_amount is null or (used_amount >= 0 and used_amount <= amount))),
    constraint ck_credit_override_revoked check ((status = 'REVOKED') = (revoked_at is not null))
);

-- At most one live override per customer.
create unique index ux_credit_override_active on credit_override (tenant_id, party_id) where status = 'ACTIVE';
create index ix_credit_override_party on credit_override (tenant_id, party_id, granted_at desc);

-- Immutability backstop (the services refuse first with a friendly error): what was granted never changes, an ACTIVE
-- row can leave that state once, a finished row never changes, and an override cannot be used after valid_until.
create function credit_override_guard() returns trigger language plpgsql as $$
begin
    if new.tenant_id <> old.tenant_id or new.party_id <> old.party_id or new.amount <> old.amount
       or new.valid_until <> old.valid_until or new.reason <> old.reason or new.granted_by <> old.granted_by
       or new.granted_at <> old.granted_at then
        raise exception 'credit_override: what was granted cannot change' using errcode = 'check_violation';
    end if;
    if old.status <> 'ACTIVE' then
        raise exception 'credit_override: a finished override cannot change' using errcode = 'check_violation';
    end if;
    if new.status = 'USED' and old.valid_until <= now() then
        raise exception 'credit_override: an expired override cannot be used' using errcode = 'check_violation';
    end if;
    return new;
end $$;
create trigger trg_credit_override_guard before update on credit_override
    for each row execute function credit_override_guard();
alter table credit_override enable row level security;
create policy tenant_isolation on credit_override using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('party.credit.manage', 'Set a customer''s credit limit and credit days'),
    ('credit.override.grant', 'Let one bill go above a customer''s credit limit, and take that permission back');
insert into role_permission (role, permission_code) values
    ('OWNER', 'party.credit.manage'), ('OWNER', 'credit.override.grant'),
    ('ACCOUNTANT', 'party.credit.manage'), ('ACCOUNTANT', 'credit.override.grant');
