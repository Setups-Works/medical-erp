-- taxation: GST rate of the HSN codes a pharmacy sells, behind the "Fetch GST" button (GST-09). A suggestion only: a
-- business's own rate is still tax_rate + hsn_tax, saved by a person. Reference data for every tenant, read only.
-- Source: PIB press release of the 56th GST Council meeting (03-09-2025), rates from 22-09-2025; see
-- RESEARCHED_ANSWERS.md R-78. A rate change is a new migration (new rows with a later effective_from).
create table hsn_gst_reference (
    hsn            varchar(8)    not null,
    applies_to     varchar(200)  not null,
    rate           numeric(7,4)  not null,
    effective_from date          not null,
    sort_order     integer       not null,
    constraint pk_hsn_gst_reference primary key (hsn, applies_to, effective_from),
    constraint ck_hsn_gst_reference_hsn check (hsn ~ '^[0-9]{4}([0-9]{2}){0,2}$'),
    constraint ck_hsn_gst_reference_rate check (rate >= 0 and rate <= 100)
);
insert into hsn_gst_reference (hsn, applies_to, rate, effective_from, sort_order) values
    ('3004', 'Drugs and medicines (the named life-saving drugs are nil)', 5, date '2025-09-22', 1),
    ('3004', 'The 36 named life-saving drugs only (cancer, rare and severe chronic disease)', 0, date '2025-09-22', 2),
    ('3003', 'Medicaments in bulk, not in measured doses or retail packs', 5, date '2025-09-22', 3),
    ('3002', 'Blood products, antisera, vaccines and immunological products (the named life-saving drugs are nil)', 5, date '2025-09-22', 4),
    ('3002', 'The 36 named life-saving drugs only (cancer, rare and severe chronic disease)', 0, date '2025-09-22', 5),
    ('3001', 'Gland and organ extracts, heparin', 5, date '2025-09-22', 6),
    ('3005', 'Wadding, gauze, bandages, dressings and adhesive plasters', 5, date '2025-09-22', 7),
    ('3006', 'Sutures, surgical adhesives and other Chapter 30 Note 4 goods', 5, date '2025-09-22', 8),
    ('3822', 'Diagnostic kits and reagents', 5, date '2025-09-22', 9),
    ('4014', 'Nipples of feeding bottles', 5, date '2025-09-22', 10),
    ('4015', 'Surgical and medical examination rubber gloves', 5, date '2025-09-22', 11),
    ('3926', 'Feeding bottles and plastic beads only', 5, date '2025-09-22', 12),
    ('9001', 'Contact lenses and spectacle lenses', 5, date '2025-09-22', 13),
    ('9003', 'Spectacle and goggle frames, mountings and parts', 5, date '2025-09-22', 14),
    ('9004', 'Spectacles and goggles for correcting vision', 5, date '2025-09-22', 15),
    ('9018', 'Medical, surgical, dental and veterinary instruments (syringes, needles, BP monitors)', 5, date '2025-09-22', 16),
    ('9019', 'Massage, oxygen, aerosol and respiration therapy apparatus', 5, date '2025-09-22', 17),
    ('9020', 'Other breathing appliances and gas masks', 5, date '2025-09-22', 18),
    ('9022', 'X-ray and radiation apparatus for medical use', 5, date '2025-09-22', 19),
    ('9025', 'Thermometers for medical use', 5, date '2025-09-22', 20),
    ('9027', 'Instruments for physical or chemical analysis for medical use', 5, date '2025-09-22', 21),
    ('9619', 'Napkins and napkin liners for babies, clinical diapers. Not sanitary pads', 5, date '2025-09-22', 22),
    ('3304', 'Talcum powder and face powder only', 5, date '2025-09-22', 23),
    ('3305', 'Hair oil and shampoo only', 5, date '2025-09-22', 24),
    ('3306', 'Toothpaste and dental floss only', 5, date '2025-09-22', 25),
    ('33061010', 'Tooth powder', 5, date '2025-09-22', 26),
    ('3307', 'Shaving cream, shaving lotion and aftershave only', 5, date '2025-09-22', 27),
    ('3401', 'Toilet soap bars and cakes only (not industrial soap)', 5, date '2025-09-22', 28),
    ('96032100', 'Toothbrushes', 5, date '2025-09-22', 29),
    ('2106', 'Food preparations and supplements not listed elsewhere (not pan masala)', 5, date '2025-09-22', 30),
    ('21069091', 'Diabetic foods', 5, date '2025-09-22', 31),
    ('1901', 'Malt extract and food preparations of flour, starch or milk (not 1901 20 00)', 5, date '2025-09-22', 32);
