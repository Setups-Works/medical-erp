-- party: interest on overdue (PTY-29) and one party in both roles (PTY-25). Both rest on rules a CA has not confirmed
-- (R-06 interest is GST-bearing, confidence A; R-35 netting needs the party's agreement, confidence C), so each is its own
-- tenant setting, OFF by default: party.interest_enabled and party.net_outstanding_enabled.
-- ⚠ Prakalya / the CA to confirm the interest bases, who may set them and that netting is only ever shown, never posted.

insert into lookup_option (list_code, code, label, sort_order) values
    ('setting_group', 'PARTIES', 'Customers and suppliers', 7),
    ('interest_basis', 'SIMPLE_365', 'Simple interest, 365-day year', 1),
    ('interest_basis', 'SIMPLE_360', 'Simple interest, 360-day year', 2),
    ('interest_basis', 'COMPOUND_MONTHLY', 'Compound interest, monthly', 3);

alter table party
    add column interest_pct       numeric(7,4),
    add column interest_basis     varchar(50),
    add column interest_basis_list varchar(50) generated always as ('interest_basis') stored,
    add constraint ck_party_interest_pct check (interest_pct is null or (interest_pct > 0 and interest_pct <= 100)),
    -- A rate and a basis belong together.
    add constraint ck_party_interest_pair check ((interest_pct is null) = (interest_basis is null)),
    add constraint fk_party_interest_basis foreign key (interest_basis_list, interest_basis) references lookup_option (list_code, code);

-- A supplier and a customer that are the same business (PTY-25). One link per supplier and per customer.
create table party_role_link (
    id           uuid         primary key,
    tenant_id    uuid         not null references tenant (id),
    supplier_id  uuid         not null,
    customer_id  uuid         not null,
    created_at   timestamptz  not null,
    created_by   uuid,
    updated_at   timestamptz  not null,
    updated_by   uuid,
    version      bigint       not null default 0,
    constraint fk_role_link_supplier foreign key (supplier_id, tenant_id) references party (id, tenant_id),
    constraint fk_role_link_customer foreign key (customer_id, tenant_id) references party (id, tenant_id),
    constraint ck_role_link_two_parties check (supplier_id <> customer_id),
    constraint uq_role_link_supplier unique (tenant_id, supplier_id),
    constraint uq_role_link_customer unique (tenant_id, customer_id)
);
alter table party_role_link enable row level security;
create policy tenant_isolation on party_role_link using (tenant_id = app_current_tenant() or app_rls_bypass())
    with check (tenant_id = app_current_tenant() or app_rls_bypass());

insert into permission (code, description) values
    ('party.interest.manage', 'Set the interest on overdue of a supplier or customer'),
    ('party.rolelink.manage', 'Link a supplier and a customer that are the same business');
insert into role_permission (role, permission_code) values
    ('OWNER', 'party.interest.manage'), ('ACCOUNTANT', 'party.interest.manage'),
    ('OWNER', 'party.rolelink.manage'), ('ACCOUNTANT', 'party.rolelink.manage');

insert into setting_definition (key, value_type, list_code, default_value, min_value, max_value, sort_order,
                                label, help, group_code)
select k.key, 'BOOLEAN', null, 'false', null, null, (select coalesce(max(sort_order), 0) from setting_definition) + k.n,
       k.label, k.help, 'PARTIES'
  from (values
    ('party.interest_enabled', 1, 'Interest on overdue payments',
     'Lets you set an interest rate and basis on a supplier or customer and see the interest on their overdue bills. Off until the interest rules are confirmed; interest is part of the value of supply and carries GST when charged.'),
    ('party.net_outstanding_enabled', 2, 'Net what a business owes and is owed',
     'Shows, for a business that is both a customer and a supplier, what they owe you less what you owe them. It is only shown, never posted: setting one against the other needs their agreement.')
  ) as k(key, n, label, help);
