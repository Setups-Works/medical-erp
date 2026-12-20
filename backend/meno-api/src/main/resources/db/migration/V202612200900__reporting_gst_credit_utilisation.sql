-- reporting: the order in which GST input tax credit pays output tax (DSH-05, GST payable). A rule of law, not of a
-- tenant: a global reference table, effective-dated, so a change in the order is new rows and no code.
-- Source: CBIC Circular 98/17/2019-GST (23 April 2019), sections 49, 49A and 49B of the CGST Act and rule 88A, in
-- force for this order from 29 March 2019. Compensation cess credit pays only cess (GST (Compensation to States) Act,
-- s. 11). Recorded in docs/compliance/RESEARCHED_ANSWERS.md.
create table gst_credit_utilisation (
    effective_from  date        not null,
    step            smallint    not null,
    credit_head     varchar(4)  not null,
    liability_head  varchar(4)  not null,
    constraint pk_gst_credit_utilisation primary key (effective_from, credit_head, liability_head),
    constraint ck_gst_credit_utilisation_step check (step between 1 and 99),
    constraint ck_gst_credit_utilisation_heads check (credit_head in ('IGST', 'CGST', 'SGST', 'CESS')
        and liability_head in ('IGST', 'CGST', 'SGST', 'CESS'))
);

insert into gst_credit_utilisation (effective_from, step, credit_head, liability_head) values
    ('2019-03-29', 1, 'IGST', 'IGST'),
    ('2019-03-29', 2, 'IGST', 'CGST'),
    ('2019-03-29', 2, 'IGST', 'SGST'),
    ('2019-03-29', 4, 'CGST', 'CGST'),
    ('2019-03-29', 5, 'CGST', 'IGST'),
    ('2019-03-29', 6, 'SGST', 'SGST'),
    ('2019-03-29', 7, 'SGST', 'IGST'),
    ('2019-03-29', 8, 'CESS', 'CESS');
