-- identity: counter PIN (PLT-10). One salted hash per person, with its own failed-attempt count and lockout (a wrong PIN never locks the password). Length, attempts and lock time are configuration (meno.identity.pin).
create table user_pin (
    tenant_id       uuid         not null references tenant (id),
    user_id         uuid         not null references app_user (id) on delete cascade,
    pin_hash        varchar(200) not null,
    failed_attempts integer      not null default 0,
    locked_until    timestamptz,
    created_at      timestamptz  not null,
    created_by      uuid,
    updated_at      timestamptz  not null,
    updated_by      uuid,
    version         bigint       not null default 0,
    primary key (tenant_id, user_id),
    constraint uq_user_pin_user unique (user_id),
    constraint ck_user_pin_hash check (length(btrim(pin_hash)) > 0),
    constraint ck_user_pin_attempts check (failed_attempts >= 0)
);
alter table user_pin enable row level security;
create policy tenant_isolation on user_pin using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
