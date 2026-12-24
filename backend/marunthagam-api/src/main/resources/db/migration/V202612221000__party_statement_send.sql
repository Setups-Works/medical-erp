-- party: account statements (PTY-13, /masters/customers/[id]/statement and the supplier twin).
-- A statement is built from the ledger on demand and never stored; what IS recorded is each time one was sent to the
-- party by email or WhatsApp: who sent it, to which channel, for which period and the closing balance printed on it, so the
-- business can see what the party was told and when. Append-only: a row is never changed or deleted (a failed attempt is
-- its own row). No contact number or address is stored, only a masked hint.

create table statement_send (
    id              uuid          primary key,
    tenant_id       uuid          not null references tenant (id),
    party_id        uuid          not null references party (id),
    channel         varchar(10)   not null,
    from_date       date,
    to_date         date,
    closing_amount  numeric(18,4) not null,
    closing_side    varchar(3)    not null,
    recipient_hint  varchar(60)   not null,
    status          varchar(10)   not null,
    failure_code    varchar(60),
    sent_by         uuid          not null,
    sent_at         timestamptz   not null,
    created_at      timestamptz   not null,
    created_by      uuid,
    updated_at      timestamptz   not null,
    updated_by      uuid,
    version         bigint        not null default 0,
    constraint ck_statement_send_channel check (channel in ('EMAIL', 'WHATSAPP')),
    constraint ck_statement_send_status check (status in ('SENT', 'FAILED')),
    constraint ck_statement_send_side check (closing_side in ('DR', 'CR', 'NIL')),
    constraint ck_statement_send_amount check (closing_amount >= 0),
    constraint ck_statement_send_range check (from_date is null or to_date is null or from_date <= to_date),
    constraint ck_statement_send_hint check (recipient_hint = btrim(recipient_hint) and char_length(recipient_hint) >= 1
        and recipient_hint !~ '[[:cntrl:]]'),
    constraint ck_statement_send_failure check ((status = 'FAILED') = (failure_code is not null))
);

create index ix_statement_send_party on statement_send (tenant_id, party_id, sent_at desc);

alter table statement_send enable row level security;
create policy tenant_isolation on statement_send using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

create function statement_send_append_only() returns trigger language plpgsql as $$
begin
    raise exception 'statement sends are append-only' using errcode = '23000';
end $$;
create trigger trg_statement_send_rows before update or delete on statement_send
    for each row execute function statement_send_append_only();

-- Downloading the PDF needs party.ledger.view (what the ledger needs). Sending it to the party is a separate permission:
-- the owner and the accountant (PAGES.md: OW AC; no wholesale-manager role exists yet, so none is granted).
insert into permission (code, description) values
    ('party.statement.send', 'Send a customer''s or supplier''s account statement by email or WhatsApp');
insert into role_permission (role, permission_code) values
    ('OWNER', 'party.statement.send'),
    ('ACCOUNTANT', 'party.statement.send');
