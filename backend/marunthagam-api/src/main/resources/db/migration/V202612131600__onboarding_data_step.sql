-- Onboarding data step (/onboarding/data, AUT-10, PLT-16, INV-11, PTY-10): the step becomes available, the three paths
-- are an option list (rule 13), and the two new import types get their permissions.
-- ⚠ Who may import opening stock (owner and inventory manager) is the builder's choice, Prakalya to confirm.

update onboarding_step set available = true where code = 'DATA';

insert into lookup_option (list_code, code, label, sort_order) values
    ('onboarding_data_path', 'START_FRESH', 'Start fresh', 1),
    ('onboarding_data_path', 'TEMPLATES', 'Excel or CSV files', 2),
    ('onboarding_data_path', 'MIGRATE', 'Move from my current software', 3);

insert into permission (code, description) values
    ('inventory.opening.manage', 'Import opening stock by batch');

insert into role_permission (role, permission_code) values
    ('OWNER', 'inventory.opening.manage'),
    ('INVENTORY_MANAGER', 'inventory.opening.manage');
