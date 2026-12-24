-- approval: a second person for sensitive settings (ADM-19).
-- A business may ask that a change to its tax settings, number series, posting rules, own bank accounts or price lists is saved
-- only after someone else approves it. A request is keyed by the exact change (entity_id is derived from it), so an approval
-- can't be used for another change, and used_at marks it used when the change is saved, so it works once.
-- These kinds have a rule (on or off) but no value. Every rule is off until the owner switches it on.

alter table approval_type add column rule_based boolean not null default true;
update approval_type set rule_based = false where code = 'DISCOUNT';

insert into approval_type (code, label, entity_type, amount_based, rule_based, sort_order) values
    ('SETTING_TAX', 'Tax settings', 'SETTING', false, true, 110),
    ('SETTING_SERIES', 'Number series', 'SETTING', false, true, 120),
    ('SETTING_POSTING', 'Posting rules', 'SETTING', false, true, 130),
    ('SETTING_BANK', 'Own bank accounts', 'SETTING', false, true, 140),
    ('SETTING_PRICE', 'Price lists', 'SETTING', false, true, 150);

alter table approval_request add column used_at timestamptz;
alter table approval_request add constraint ck_approval_request_used check (used_at is null or status = 'APPROVED');
-- A used approval no longer blocks asking for the same change again.
drop index ux_approval_request_live;
create unique index ux_approval_request_live on approval_request (tenant_id, approval_type, entity_id)
    where status in ('PENDING', 'APPROVED') and used_at is null;

-- The accountant changes these settings, so may see the answer to their own requests (the service limits the list to those).
insert into role_permission (role, permission_code) values ('ACCOUNTANT', 'approval.request.view')
    on conflict do nothing;
