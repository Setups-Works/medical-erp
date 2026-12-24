-- catalog: HSN codes a pharmacy commonly uses, offered as a dropdown on the medicine form (CAT-02). Suggestions only:
-- any 4, 6 or 8 digit code can still be typed, and no GST rate is implied (that comes from hsn_tax). Short names of
-- the tariff headings, not their legal text. Reference data for every tenant. Source: RESEARCHED_ANSWERS.md R-01.
create table hsn_reference (
    code        varchar(8)   primary key,
    description varchar(120) not null,
    sort_order  integer      not null,
    constraint ck_hsn_reference_code check (code ~ '^[0-9]{4}([0-9]{2}){0,2}$')
);
insert into hsn_reference (code, description, sort_order) values
    ('3004', 'Medicines in doses or retail packs', 1),
    ('3003', 'Medicines in bulk, not in doses', 2),
    ('3002', 'Vaccines, blood products, antisera', 3),
    ('3005', 'Bandages, gauze, cotton, dressings', 4),
    ('3006', 'Sutures, first-aid kits, contraceptives and similar', 5),
    ('3001', 'Gland and organ extracts', 6),
    ('2106', 'Food supplements and nutrition preparations', 7),
    ('1901', 'Infant and malt-based foods', 8),
    ('3822', 'Diagnostic reagents and test strips', 9),
    ('9018', 'Medical instruments, syringes, needles', 10),
    ('9025', 'Thermometers', 11),
    ('4015', 'Rubber gloves', 12),
    ('9619', 'Sanitary pads and diapers', 13),
    ('3304', 'Skin care and beauty preparations', 14),
    ('3306', 'Toothpaste and oral care', 15),
    ('3401', 'Soap', 16);
