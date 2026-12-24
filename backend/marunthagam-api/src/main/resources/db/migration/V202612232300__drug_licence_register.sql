-- compliance: drug licence management (/compliance/licences, CMP-05, PTY-04). A register of the business's own licences and its parties' licences with their expiry, and the
-- tenant setting that blocks a sale to a retailer whose drug licence has expired. ⚠ Whether such a sale must be refused is not confirmed (RESEARCHED_ANSWERS.md, confidence C),
-- so the setting is OFF by default.
insert into setting_definition (key, value_type, list_code, default_value, min_value, max_value, sort_order, label, help, group_code)
values ('sales.block_expired_retailer_licence', 'BOOLEAN', null, 'false', null, null,
        (select coalesce(max(sort_order), 0) + 1 from setting_definition),
        'Block sales to a retailer whose drug licence has expired',
        'A wholesale bill to a retailer is refused when the retailer''s drug licence has ended or is not on file. Off until your pharmacist confirms the rule.', 'PARTIES');

insert into permission (code, description) values ('compliance.licence.view', 'See the drug licence register: own and parties'' licences with their expiry');
insert into role_permission (role, permission_code) values
    ('OWNER', 'compliance.licence.view'), ('BRANCH_MANAGER', 'compliance.licence.view'), ('AUDITOR', 'compliance.licence.view');
