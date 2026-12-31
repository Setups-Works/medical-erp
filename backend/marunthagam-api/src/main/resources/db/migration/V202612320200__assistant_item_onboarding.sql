-- AI item onboarding (MKT-09, /masters/items/ai-onboard): the model may read the medicine lines of a supplier's bill and
-- propose details. Nothing it proposes is saved here; a person confirms each medicine on the ordinary form.
-- The 2026-12 assistant notice does not mention bill lines, so the owner switches this on separately, off by default.
alter table ai_setting
    add column items_enabled boolean not null default false,
    add column items_consent_by uuid,
    add column items_consent_at timestamptz,
    add constraint ck_ai_setting_items check (not items_enabled or (items_consent_by is not null and items_consent_at is not null));

-- A bill reading counts against the same daily quota, but belongs to no conversation.
alter table ai_question_log
    alter column conversation_id drop not null,
    add column kind varchar(12) not null default 'CHAT',
    add constraint ck_ai_question_kind check (kind in ('CHAT', 'ITEMS')),
    add constraint ck_ai_question_conversation check (kind <> 'CHAT' or conversation_id is not null);

insert into permission (code, description) values
    ('assistant.items.propose', 'Let the AI read a supplier bill and propose new medicines');
insert into role_permission (role, permission_code) values
    ('OWNER', 'assistant.items.propose'),
    ('INVENTORY_MANAGER', 'assistant.items.propose');
