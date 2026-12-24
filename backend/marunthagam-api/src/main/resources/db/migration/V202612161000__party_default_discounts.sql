-- party: default discounts of a supplier, customer or retailer (PTY-27), for sale and purchase documents to copy.
-- A null means "not set". How the three combine on a document is PRC-05 (⚠, not decided here).
-- ⚠ Who may change them (owner and branch manager) is the builder's choice, Prakalya to confirm.
alter table party
    add column discount_pct         numeric(5,2),
    add column cash_discount_pct    numeric(5,2),
    add column special_discount_pct numeric(5,2),
    add constraint ck_party_discount check (discount_pct between 0 and 100),
    add constraint ck_party_cash_discount check (cash_discount_pct between 0 and 100),
    add constraint ck_party_special_discount check (special_discount_pct between 0 and 100);

insert into permission (code, description) values
    ('party.discount.manage', 'Set a supplier''s or customer''s default discounts');
insert into role_permission (role, permission_code) values
    ('OWNER', 'party.discount.manage'),
    ('BRANCH_MANAGER', 'party.discount.manage');
