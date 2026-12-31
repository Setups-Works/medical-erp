-- taxation: GST rate presets for a pharmacy (GST-09). Suggestions that fill the "Add tax rate" form; a business's own
-- rates stay in tax_rate and nothing is added for it. Reference data, the same for every tenant, so a new rate
-- notification is a new migration, not a code change. Source and confidence: RESEARCHED_ANSWERS.md R-01.
create table tax_rate_preset (
    code        varchar(30)  primary key,
    label       varchar(80)  not null,
    note        varchar(200) not null,
    rate        numeric(7,4) not null,
    cess        numeric(7,4) not null default 0,
    valid_from  date         not null,
    source_url  varchar(300) not null,
    sort_order  integer      not null,
    constraint ck_tax_rate_preset_code check (code ~ '^[A-Z][A-Z0-9_]{0,29}$'),
    constraint ck_tax_rate_preset_rate check (rate between 0 and 100 and rate = round(rate, 2)),
    constraint ck_tax_rate_preset_cess check (cess between 0 and 100 and cess = round(cess, 2))
);
insert into tax_rate_preset (code, label, note, rate, valid_from, source_url, sort_order) values
    ('MEDICINE', 'Medicines and medical devices', 'Most medicines and most medical devices.', 5, date '2025-09-22',
     'https://www.gstcouncil.gov.in/sites/default/files/2025-09/faq.pdf', 1),
    ('LIFE_SAVING', 'Nil-rated life-saving drugs', 'Only the drugs named in the Nil list, such as some cancer and rare disease medicines.', 0, date '2025-09-22',
     'https://www.gstcouncil.gov.in/sites/default/files/2025-09/faq.pdf', 2),
    ('STANDARD', 'Other goods (standard rate)', 'Goods outside the medicine lists, such as many cosmetics.', 18, date '2025-09-22',
     'https://www.pib.gov.in/PressReleasePage.aspx?PRID=2163555', 3);
