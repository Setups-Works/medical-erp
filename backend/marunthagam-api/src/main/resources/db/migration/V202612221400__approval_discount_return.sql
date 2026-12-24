-- approval: the discount and return kinds of PLT-19.
-- DISCOUNT: a cashier asks a manager to allow a counter bill's discount above the role limit (POS-21). The request is keyed by the
-- bill's own client id (its Idempotency-Key), so the bill that posts with that key is let through once approved; the value held is
-- the highest discount percent approved. It has no value rule (amount_based false): it is made when the limit is hit.
-- RETURN: a sales return above the owner's value needs a second person (rule like Purchase).
insert into approval_type (code, label, entity_type, amount_based, sort_order) values
    ('DISCOUNT', 'Discount above the limit', 'POS_BILL', false, 20),
    ('RETURN', 'Return above a value', 'SALES_RETURN', true, 30);

-- Asking is for counter staff (POS-21); deciding stays with approval.request.decide (OWNER, BRANCH_MANAGER).
insert into permission (code, description) values
    ('approval.discount.request', 'Ask a manager to allow a counter bill''s discount above your limit');
insert into role_permission (role, permission_code) values
    ('OWNER', 'approval.discount.request'), ('BRANCH_MANAGER', 'approval.discount.request'),
    ('PHARMACIST', 'approval.discount.request'), ('BILLING_OPERATOR', 'approval.discount.request'),
    ('CASHIER', 'approval.discount.request');
-- A counter person who asked can see the answer to their own request (the list is limited to what they asked in the service).
insert into role_permission (role, permission_code) values
    ('PHARMACIST', 'approval.request.view'), ('BILLING_OPERATOR', 'approval.request.view'), ('CASHIER', 'approval.request.view');
