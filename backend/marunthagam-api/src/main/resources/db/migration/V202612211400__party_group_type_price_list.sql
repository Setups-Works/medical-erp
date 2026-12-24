-- PTY-12: the kind of customer group (FEATURES.md names them; kept as rows, not code) and its default price list.
-- Both optional, so existing groups stay as they are.
create table party_group_type (
    code        varchar(20)  primary key,
    label       varchar(40)  not null,
    sort_order  integer      not null
);
insert into party_group_type (code, label, sort_order) values
    ('INDIVIDUAL', 'Individual', 1), ('RETAILER', 'Retailer', 2), ('HOSPITAL', 'Hospital', 3),
    ('INSTITUTION', 'Institution', 4);

alter table party_group add column group_type varchar(20) references party_group_type (code);
alter table party_group add column price_list_id uuid;
alter table party_group add constraint fk_party_group_price_list
    foreign key (price_list_id, tenant_id) references price_list (id, tenant_id);
