-- GST-07: Notification 05/2026-CT splits CMP-08 Table 3 / GSTR-4 Table 5 into goods, services and ECO services from 01-11-2026,
-- so from the October to December 2026 statement.
alter table composition_return_rule add column goods_services_rows boolean not null default false;
insert into composition_return_rule values ('2026-10-01', 0.5, 0.5, 18, 6, 30, true);
