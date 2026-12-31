-- Prescription-linked billing (POS-06, Hub BE #1306 / FE #1307): linking an already captured prescription to a posted
-- sale. No schema change: prescription.invoice_id / invoice_number_snapshot (with ck_prescription_invoice_pair),
-- updated_at / updated_by and version already hold everything the link needs.
-- Who may link is the builder's choice (Prakalya to confirm): the roles that bill or dispense and the people who
-- manage the branch.
insert into permission (code, description) values
    ('compliance.prescription.link', 'Link a captured prescription to a posted sale');

insert into role_permission (role, permission_code) values
    ('OWNER', 'compliance.prescription.link'),
    ('PHARMACIST', 'compliance.prescription.link'),
    ('BILLING_OPERATOR', 'compliance.prescription.link'),
    ('BRANCH_MANAGER', 'compliance.prescription.link');
