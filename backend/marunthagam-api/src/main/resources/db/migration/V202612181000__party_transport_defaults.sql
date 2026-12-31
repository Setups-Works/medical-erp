-- party: default transporter, transport mode and vehicle type of a supplier, customer or retailer (PTY-26), for GRN,
-- delivery and e-way bill documents to pre-fill later. Nothing reads them yet.
--
-- Transport mode and vehicle type are the e-way bill option values (RESEARCHED_ANSWERS.md R-56, confidence B: official
-- NIC page not readable, several consistent secondary sources). They are rows in lookup_option, never code. Because the
-- confidence is below A, the whole defaults feature is the tenant setting party.transport_defaults, OFF by default.
-- ⚠ Prakalya to confirm the values and who may change the defaults (owner, branch manager, inventory manager).

-- The composite foreign keys below need this; transporter already has a primary key on id.
alter table transporter
    add constraint uq_transporter_tenant_id unique (id, tenant_id);

insert into lookup_option (list_code, code, label, sort_order) values
    ('transport_mode', 'ROAD', 'Road', 1),
    ('transport_mode', 'RAIL', 'Rail', 2),
    ('transport_mode', 'AIR', 'Air', 3),
    ('transport_mode', 'SHIP', 'Ship', 4),
    ('vehicle_type', 'REGULAR', 'Regular', 1),
    ('vehicle_type', 'ODC', 'Over dimensional cargo', 2);

alter table party
    add column transporter_id        uuid,
    add column transport_mode        varchar(50),
    -- Which option list each column comes from, so one foreign key keeps it to that list.
    add column transport_mode_list   varchar(50) generated always as ('transport_mode') stored,
    add column vehicle_type          varchar(50),
    add column vehicle_type_list     varchar(50) generated always as ('vehicle_type') stored,
    -- A null transporter_id is not checked; tenant_id is never null, so another business's transporter is refused.
    add constraint fk_party_transporter foreign key (transporter_id, tenant_id) references transporter (id, tenant_id),
    add constraint fk_party_transport_mode foreign key (transport_mode_list, transport_mode) references lookup_option (list_code, code),
    add constraint fk_party_vehicle_type foreign key (vehicle_type_list, vehicle_type) references lookup_option (list_code, code);
create index ix_party_transporter on party (tenant_id, transporter_id) where transporter_id is not null;

insert into permission (code, description) values
    ('party.transport.manage', 'Set a supplier''s or customer''s default transporter, transport mode and vehicle type');
insert into role_permission (role, permission_code) values
    ('OWNER', 'party.transport.manage'),
    ('BRANCH_MANAGER', 'party.transport.manage'),
    ('INVENTORY_MANAGER', 'party.transport.manage'),
    -- The Transporters page lists OW IM WM; there is no wholesale-manager role in the seed yet. Inventory manager reads.
    ('INVENTORY_MANAGER', 'sales.master.view');

insert into setting_definition (key, value_type, list_code, default_value, min_value, max_value, sort_order,
                                label, help, group_code)
select 'party.transport_defaults', 'BOOLEAN', null, 'false',  null, null,
       (select coalesce(max(sort_order), 0) from setting_definition) + 1,
       'Default transporter on suppliers and customers',
       'Lets you save a default transporter, transport mode and vehicle type on a supplier or customer. Off until the transport mode and vehicle type values are confirmed.',
       'STOCK';
