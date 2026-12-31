-- GST-07: the composition rate and return due dates, effective-dated (RESEARCHED_ANSWERS R-57). Platform data, no tenant.
create table composition_return_rule (
    valid_from     date         primary key,
    cgst_percent   numeric(6,3) not null check (cgst_percent >= 0),
    sgst_percent   numeric(6,3) not null check (sgst_percent >= 0),
    cmp08_due_day  smallint     not null check (cmp08_due_day between 1 and 28),
    gstr4_due_month smallint    not null check (gstr4_due_month between 1 and 12),
    gstr4_due_day  smallint     not null check (gstr4_due_day between 1 and 30)
);
insert into composition_return_rule values ('2019-04-01', 0.5, 0.5, 18, 4, 30);
insert into composition_return_rule values ('2024-04-01', 0.5, 0.5, 18, 6, 30);
