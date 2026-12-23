-- ADM-20: a chain's own logo, accent colour, custom domain and message footers.
create table tenant_branding (
    tenant_id       uuid         primary key references tenant (id),
    logo            text,
    accent          char(7),
    custom_domain   varchar(253),
    email_footer    varchar(500),
    whatsapp_footer varchar(200),
    updated_at      timestamptz  not null,
    updated_by      uuid,
    version         bigint       not null default 0,
    constraint ck_tenant_branding_logo check (logo is null or (logo ~ '^data:image/(png|jpeg);base64,' and length(logo) <= 280000)),
    constraint ck_tenant_branding_accent check (accent is null or accent ~ '^#[0-9a-f]{6}$'),
    constraint ck_tenant_branding_domain check (custom_domain is null
        or custom_domain ~ '^([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}$')
);
create unique index uq_tenant_branding_domain on tenant_branding (custom_domain) where custom_domain is not null;
alter table tenant_branding enable row level security;
create policy tenant_isolation on tenant_branding
    using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values ('tenancy.branding.manage', 'Change the business''s logo, colour and message footers');
insert into role_permission (role, permission_code) values ('OWNER', 'tenancy.branding.manage');
