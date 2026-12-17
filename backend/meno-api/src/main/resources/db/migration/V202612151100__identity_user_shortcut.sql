-- identity: a person's own keyboard shortcuts (/me/shortcuts, MKT-08). One row per action they changed; everything else
-- is the product default from KEYBOARD_SHORTCUTS.md. Only single key combinations can be changed (a function key, or
-- Ctrl / Alt with a key); the G and N sequences stay as they are. Two actions of one person never share a key.
create table user_shortcut (
    tenant_id    uuid         not null references tenant (id),
    user_id      uuid         not null,
    shortcut_id  varchar(80)  not null,
    keys         varchar(30)  not null,
    created_at   timestamptz  not null,
    updated_at   timestamptz  not null,
    version      bigint       not null default 0,
    primary key (tenant_id, user_id, shortcut_id),
    constraint fk_user_shortcut_user foreign key (user_id) references app_user (id) on delete cascade,
    constraint ck_user_shortcut_id check (shortcut_id ~ '^[a-z]+\.[a-z0-9-]{1,70}$'),
    constraint ck_user_shortcut_keys check (keys ~
        '^(F([1-9]|1[0-2])|((Ctrl|Alt)\+){1,2}(Shift\+)?([A-Z0-9]|F([1-9]|1[0-2])|Esc|Del|Enter|Tab|Space|←|↑|→|↓|[-=,./;''\[\]\\]))$'),
    constraint uq_user_shortcut_keys unique (tenant_id, user_id, keys)
);
alter table user_shortcut enable row level security;
create policy tenant_isolation on user_shortcut using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());
