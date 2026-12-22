-- platform: responsible disclosure (SEC-16; /.well-known/security.txt and /security/disclosure).
--
-- The hall of fame: people who reported a vulnerability and are thanked on the public page. MENO-wide, not tenant-owned:
-- staff (platform.security.manage) write it; anyone may read the rows marked published, nothing else. Only a fixed
-- issue can be credited, and the page shows the reporter's name and link only because staff entered them with the
-- reporter's agreement. The policy text, the contact and the response times are configuration, not rows.

create table disclosure_credit (
    id             uuid         primary key,
    reporter_name  varchar(80)  not null,
    reporter_link  varchar(200),
    title          varchar(160) not null,
    severity       varchar(10)  not null references security_severity (code),
    reported_on    date         not null,
    fixed_on       date,
    published      boolean      not null default false,
    created_at     timestamptz  not null default now(),
    created_by     uuid,
    updated_at     timestamptz  not null default now(),
    updated_by     uuid,
    version        bigint       not null default 1,
    constraint ck_disclosure_credit_name check (length(btrim(reporter_name)) between 2 and 80),
    constraint ck_disclosure_credit_title check (length(btrim(title)) between 3 and 160),
    constraint ck_disclosure_credit_link check (reporter_link is null or reporter_link ~ '^https://[^[:space:]]{3,190}$'),
    constraint ck_disclosure_credit_dates check (fixed_on is null or fixed_on >= reported_on),
    constraint ck_disclosure_credit_fixed check (not published or fixed_on is not null)
);
create index ix_disclosure_credit_published on disclosure_credit (published, fixed_on desc);

alter table disclosure_credit enable row level security;
create policy read_published on disclosure_credit for select using (published);
create policy platform_all on disclosure_credit for all using (app_platform() or app_rls_bypass())
    with check (app_platform() or app_rls_bypass());
