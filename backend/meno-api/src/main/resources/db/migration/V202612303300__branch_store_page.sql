-- A public web page per branch (OMN-01): address, opening hours, contact and ordering by WhatsApp. Off until published.
create table branch_store_page (
    branch_id  uuid         primary key,
    tenant_id  uuid         not null references tenant (id),
    slug       varchar(60)  not null,
    published  boolean      not null default false,
    about      varchar(500),
    whatsapp   varchar(13),
    created_at timestamptz  not null,
    created_by uuid,
    updated_at timestamptz  not null,
    updated_by uuid,
    version    bigint       not null default 1,
    constraint fk_branch_store_page_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    -- The address is shared by every business, so it is unique across all of them.
    constraint uq_branch_store_page_slug unique (slug),
    constraint ck_branch_store_page_slug check (length(slug) >= 3 and slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$'),
    constraint ck_branch_store_page_whatsapp check (whatsapp ~ '^\+91[6-9][0-9]{9}$')
);
create index ix_branch_store_page_tenant on branch_store_page (tenant_id);
-- day: 1 Monday to 7 Sunday. A day may have several spells (a lunch break). closes before opens = after midnight; the same time = 24 hours.
create table branch_opening_hours (
    tenant_id uuid     not null references tenant (id),
    branch_id uuid     not null,
    day       smallint not null,
    opens     time     not null,
    closes    time     not null,
    primary key (tenant_id, branch_id, day, opens),
    constraint fk_branch_opening_hours_branch foreign key (branch_id, tenant_id) references branch (id, tenant_id),
    constraint ck_branch_opening_hours_day check (day between 1 and 7)
);
alter table branch_store_page enable row level security;
create policy tenant_isolation on branch_store_page using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());
alter table branch_opening_hours enable row level security;
create policy tenant_isolation on branch_opening_hours using (tenant_id = app_current_tenant() or app_rls_bypass()) with check (tenant_id = app_current_tenant() or app_rls_bypass());
