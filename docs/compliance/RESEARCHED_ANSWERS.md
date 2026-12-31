# Researched answers to open rules

> Desk research of 24-11-2026 on the questions behind [RULES_TO_CONFIRM.md](RULES_TO_CONFIRM.md). **This is not expert sign-off.** Each answer says how strong its source is; the ⚠ stays at the source line until the named expert confirms, but the generated list now shows which rules have a researched answer (◐) and which are still open (☐).
> Confidence: **A** = primary text or government source read · **B** = several consistent professional sources (CA firms, law firms, GSTN advisories quoted) · **C** = single or conflicting secondary source, or our own knowledge — treat as a lead only.
> Every value below is **configuration** (`statutory_setting`, `hsn_tax`, `tds_section`, `schedule_rule`, retention policies), never code: the seed file is [`contracts/reference-data/statutory-settings.v1.json`](../../contracts/reference-data/statutory-settings.v1.json).
> "Other software" notes come from the five-product audit (COMPETITOR_AUDIT.md §6) and vendor pages; they show common practice, not law.

## How rules link to answers

The generator matches each open rule to an answer by the **Applies to** keywords (comma-separated, each a case-insensitive regular expression; the first answer that matches wins). Keep keywords specific.

| ID | Topic | Applies to | Expert |
|---|---|---|---|
| R-01 | GST rates on medicines | GST rate list, 12 ?%, 12% slab, rate per HSN, illustrative rate | CA |
| R-02 | E-invoice applicability and IRP time limit | e-invoice, IRN, turnover threshold, E-invoice applicable | CA |
| R-03 | E-way bill threshold | e-way, eway, E-Way | CA |
| R-04 | Invoice numbering and HSN digits | 16 char, invoice no\., Numbering, serial, HSN digits, GST invoice rules, Mandatory fields | CA |
| R-05 | Discounts in the value of supply | cash discount, cash_disc, scheme.*trade, discount_order, order of application, trade discount | CA |
| R-06 | Interest and late fees | Interest on overdue, interest debit note, interest basis, PTY-29 | CA |
| R-07 | Freight, insurance and packing charged with goods | freight, charges_gst, GST on charges, insurance | CA |
| R-08 | Returns, credit and debit notes | credit note, debit note, Combined bill, rate-difference, Rate-difference, returns as separate | CA |
| R-09 | Record retention | retention, Record retention, retain, ADM-09 | CA + pharmacist |
| R-10 | Rounding and the odd paisa | odd paisa, rounded to 2, round-off, Rounding | CA |
| R-11 | TDS 194Q / TCS 206C(1H) and the new Income Tax Act | 194Q, TCS, TDS / TCS, TDS/TCS, tds_section, TDS_PAYABLE, TCS_PAYABLE, ACX-06, GST-08 | CA |
| R-12 | TDS on commission | TDS on commission, commission and TDS, RPT-21 | CA |
| R-13 | MSME payments | MSME | CA |
| R-14 | Composition dealers | Composition, composition, Bill of Supply, bill of supply | CA |
| R-15 | Inter-branch transfers | Inter-branch, inter-state invoice, branch-to-branch, Branch-to-branch, different GSTINs | CA |
| R-16 | Invoice Management System | IMS, Reverse charge, RCM | CA |
| R-17 | Gift vouchers | voucher | CA |
| R-18 | Schedule H / H1 / X sale and register | Schedule H, H1, Schedule X, schedule_register, schedule_rule, Rx required | Pharmacist |
| R-19 | Cash memo, pharmacist and licence on bills | Pharmacist, pharmacist, Drug licence, drug licence, Drugs and Cosmetics Act, licence numbers, Form 20 | Pharmacist |
| R-20 | Expired and damaged stock | Expired-stock, destruction, write-off, written off, Not for Sale, expiry return | Pharmacist |
| R-21 | NPPA / DPCO ceiling prices | NPPA, DPCO, ceiling | Pharmacist + CA |
| R-22 | Online sale of medicines | online sale, e-pharmacy, OMN-0, Marketplace channels, White-label customer app | Lawyer |
| R-23 | DPDP Act and Rules | DPDP, consent, Patient data, patient data, privacy, Sign-up consent, opt-in | Lawyer |
| R-24 | CERT-In directions | CERT-In, Incidents, incident, 180-day, log retention | Lawyer |
| R-25 | SMS and WhatsApp messaging rules | DLT, SMS, WhatsApp, Marketing messages, template approval | Lawyer |
| R-26 | Doctor incentives | Doctor incentive, doctor commission, Doctor commission | Lawyer |
| R-27 | NDPS / narcotic drugs at retail | NDPS, narcotic, Narcotic, Controlled stock | Pharmacist + lawyer |
| R-28 | Banned FDCs and recalls | Banned, banned, recall, CDSCO | Pharmacist |
| R-29 | Fixed-asset depreciation rates | depreciation, ACX-04 | CA |
| R-30 | Licences of public reference data | PLT-22, PIN code, IFSC, licence check, licensing of data source, CAT-10, medicine database | Lawyer |
| R-31 | GSTIN verification service | GSTIN fetch, GSTIN verification, GSTIN \+ Fetch, PTY-15, INT-17 | CA |
| R-32 | ABHA / ABDM integration | ABHA, ABDM | Lawyer |
| R-33 | GSTR-9 annual return | GSTR-9 | CA |
| R-34 | Service items at the counter | POS-26, Service billing, SAC | CA |
| R-35 | One party as customer and supplier | both roles, Also a customer, PTY-25 | CA |
| R-36 | GST on licence (software) sales | LIC-11, License sale, licence sale | CA |
| R-37 | Advance tax reminders | advance-tax, ACX-10, Income-tax overview | CA |
| R-38 | Licensing lifecycle | LIC-06, LIC-10, Restricted mode, invoicesPerMonth, grace length, exp \(certificate\), Expiring, How Marunthagam is sold | Team |
| R-39 | Below-cost and mark-up policy | mark-up, markup, below cost, PRC-13 | Team |
| R-40 | Suggested purchase rate (PTR) | suggested_ptr, Suggested =, trade convention | Team |
| R-41 | Expiry claim basis per distributor | claim basis | Team |
| R-42 | Counter returns without a bill | without bill, RET-09 | Pharmacist |
| R-43 | Security certification timing | ISO 27001, Certification path | Team |
| R-44 | Hosting for the pilot | PostgreSQL Flexible, student subscription | Team |
| R-45 | Accessibility target | WCAG | Team |
| R-46 | Drug reference and medicine data | CAT-21, CAT-23, INT-12, DrugDB, Drug reference | Team |
| R-47 | Pilot-state drug rules (Tamil Nadu) | State rules, Tamil Nadu | Pharmacist |
| R-48 | Drug inspection pack | CMP-11, Regulatory audit, inspection pack | Pharmacist |
| R-49 | Distributor marketplace | PUR-18, Distributor marketplace | Team |
| R-50 | Rolling out a GST rate change | GST-15, rate change roll-over | CA |
| R-51 | Default chart of accounts | chart of accounts, CHART_OF_ACCOUNTS | CA |
| R-52 | AI assistant and an external LLM provider | AI assistant, LLM, Groq, AIA-03, AIA-08, R-52 | Lawyer |
| R-54 | Place of supply of goods (intra / inter-state) | GST-01, place of supply, IGST, CGST SGST | CA |
| R-68 | Public status page and maintenance notice | ADM-16, status page, maintenance notice, 72 h | Team |
| R-67 | Responsible disclosure (security.txt, safe harbour) | SEC-16, security.txt, responsible disclosure, safe harbour, hall of fame | Lawyer |
| R-64 | UPI ID shape and WhatsApp reminders | PTY-20, PTY-21, UPI ID, VPA, WhatsApp, opt-in, template | Lawyer |
| R-63 | MSME payment limits and TDS on purchases | PTY-22, PTY-23, MSME, Udyam, TDS, 194Q, 43B(h) | CA |
| R-55 | Compensation cess on a line | GST-01, cess, compensation cess | CA |
| R-56 | E-way bill transport mode and vehicle type options | transport mode, vehicle type, PTY-26 | CA |
| R-57 | Discount-cap composition and approval | PRC-06, discount cap, maximum discount per role, category discount, party discount | Team |
| R-58 | Column names in exports of other pharmacy software | PLT-26, Marg, Tally, Busy, Vyapar, GoFrugal, migration importer | Business owner |
| R-59 | Opening-balance import rules: outstanding bills and ledger openings | PLT-16, PLT-26, AUT-10, PTY-10, opening bills, ledger accounts, Dr = Cr | Accountant (CA) |
| R-62 | Alert evaluators: who is told, when an alert repeats | NTF-05, low stock, near expiry, credit overdue, licence expiry, device not synced | Business owner |
| R-60 | Schedule H1 register: particulars shown and recording from a sale | CMP-01, RPT-09, Schedule H1 register, batch, expiry, manufacturer | Pharmacist |
| R-61 | How old a prescription may be at the counter (validity period) | POS-06, CMP-03, prescription gate, Schedule H, H1, X | Pharmacist, legal adviser |
| R-74 | Giving a lower-price medicine instead of the prescribed one | POS-23, generic conversion, substitution, rule 65(11) | Pharmacist, legal adviser |
| R-75 | Who confirms a patient safety warning at the counter | CMP-13, allergy, duplicate salt, interaction, pharmacist review | Pharmacist |
| R-76 | Place of supply of a counter sale to an out-of-state customer | GST-01, POS-26, place of supply, IGST at the counter | CA |
| R-65 | Expiry and breakage returns a distributor accepts from retailers | RET-05, WHS-13, retailer expiry return, breakage return, near-expiry | Business owner, @prakalya |

## Answers

### R-63 Default chart of accounts for a pharmacy - confidence B (@prakalya to sign off, with a CA)
- Searched 19-12-2026. TallyPrime's help describes 28 predefined groups (15 primary, 13 sub-groups) with the same structure and names Marunthagam's chart uses (Capital Account, Current Assets, Current Liabilities, Sundry Debtors and Creditors, Duties & Taxes, Sales and Purchase Accounts, direct and indirect incomes and expenses and so on). It is bookkeeping convention, not a statutory rule.
- Marunthagam seeds its 24 groups and 43 ledgers of `docs/architecture/CHART_OF_ACCOUNTS.md` as configuration (`system_ledger_group`, `system_ledger`, V202612192000); every business can rename them and none can delete them.
- To confirm: the ledger list itself, and that it is on for every business without a switch (it changes no tax and files nothing).
- Sources: https://help.tallysolutions.com/tally-prime/accounting/groups-in-tallyprime/ - https://help.tallysolutions.com/tally-prime/accounting/charts-of-accounts-tally/

### R-01 GST rates on medicines — confidence B
- From **22-09-2025** most drugs and medicines moved from 12 % to **5 %**; 33 life-saving drugs moved from 12 % to **Nil** and 3 from 5 % to Nil (36 in total), per Notification 9/2025 and 10/2025-Central Tax (Rate) as reported. Some medical goods remain at 18 %. The 12 % slab no longer applies to medicines.
- Marunthagam: seed `hsn_tax` with effective-dated rows from the notification annexures (not from blogs); the GST-15 roll-out handles the change for stock bought at the old rate. Test vectors using 12 % stay as maths examples only.
- Other software: Accountune and Vyapar pharmacy pages show Nil / 5 % / 18 %; VarthagamSoft advertises "GST 2.0".
- Sources: EY tax alert on GST reduction for medicines (Sept 2025); Accountune medicine GST rate list; RegisterKaro, TaxGarden. **CA to confirm against the CBIC notification text.**
- HSN dropdown (24-12-2026, CAT-02, confidence B): short names of common pharmacy headings in `hsn_reference`; chapter 30 ends at 3006. Source: https://www.dgciskol.gov.in/Writereaddata/Downloads/CHP_30.pdf
- Presets (24-12-2026, GST-09): the GST Council's FAQ on its 56th meeting says all drugs and medicines are at 5 % except those at Nil, and medical devices are at 5 % unless exempted; effective 22-09-2025 (confidence A for 5 % and Nil, B for 18 % as the standard rate for other goods). `tax_rate_preset` holds them; they only fill the add form. Sources: https://www.gstcouncil.gov.in/sites/default/files/2025-09/faq.pdf - https://www.pib.gov.in/PressReleasePage.aspx?PRID=2163555

### R-02 E-invoice — confidence B
- Mandatory when aggregate turnover exceeded **₹5 crore** in any financial year from 2017-18 (Notification 10/2023-CT, from 01-08-2023).
- Taxpayers with AATO **≥ ₹10 crore** must report each invoice to the IRP within **30 days** of its date (GSTN advisory 05-11-2024, from 01-04-2025); older invoices are rejected.
- Marunthagam settings: `einvoice.aato_threshold = 50000000`, `einvoice.report_within_days = 30` with `einvoice.time_limit_aato = 100000000`, both effective-dated. Warn at day 20.
- Sources: Maharashtra GST copy of GSTN advisory; Tally, ClearTax, Taxmann explainers.

### R-03 E-way bill — confidence B
- Required for movement of goods with consignment value above **₹50,000** (Rule 138), including movement that is not a sale (e.g. branch transfer); states may set their own intra-state thresholds; goods in the Rule 138 annexure are exempt.
- Marunthagam: `eway.threshold` per state, effective-dated; exempt list as reference data.
- Sources: GST Council e-way bill flyer; ClearTax state-wise thresholds; Busy state-wise list.

### R-04 Invoice number and HSN digits — confidence A
- Rule 46(b): consecutive serial number, **≤ 16 characters**, letters, numerals, hyphen or slash, one or more series, unique for a financial year.
- HSN on invoices (Notification 78/2020-CT, from 01-04-2021): **4 digits** if prior-year aggregate turnover ≤ ₹5 crore, **6 digits** above ₹5 crore; GSTR-1 Table 12 follows the same.
- Marunthagam: number-series validation enforces 16 characters; HSN digit rule as a setting by turnover band.
- Sources: CBIC tax information portal (Rule 46); GST Council copy of Notification 78/2020.

### R-05 Discounts — confidence B
- Section 15(3): a discount given **before or at the time of supply and recorded on the invoice** is excluded from the taxable value. So trade discount, scheme discount and a **cash discount shown on the bill** all reduce taxable value **before** GST.
- A discount given **after** supply reduces value only if it was agreed before the supply, is linked to specific invoices and the buyer reverses the input tax credit; then it is a credit note with GST. Otherwise it is a financial credit note without GST.
- The **order of scheme vs trade discount** is a commercial convention, not law: keep it a tenant setting, default "scheme first" (as most distributors print).
- Built 18-12-2026 (PRC-05): `pricing.discount_order` LIST, default `SCHEME_FIRST`; `TRADE_FIRST` takes the trade discount off the gross first and the scheme % off the rest. The taxable value is identical (both are pre-supply discounts); only the printed amounts differ. Web re-check 18-12-2026 (GST Council FAQ on drugs and pharmaceuticals, valuation flyer, Circular 92/11/2019-GST) found no source that fixes the order; still ⚠ for @prakalya / the CA. Used by purchase entry only; sales billing does not read it yet.
- Built 19-12-2026 (PRC-10, WHS-08, Hub #1338): trade schemes are pre-supply discounts recorded on the invoice, so they reduce taxable value like the others. Which scheme applies (a retailer's own replaces the general one; the highest spend slab reached wins; free goods once per bill) is a commercial convention, not law: the builder's rule, **awaiting @prakalya sign-off**, no source needed beyond s.15(3). Free goods and their GST treatment are not decided here.
- Sources: GST Council valuation flyer; ClearTax on post-sale discounts; Grant Thornton note (Jan 2023). One source reports the Finance Act 2026 amended s.15(3)(b) and s.34 for post-sale discounts — **CA to confirm current text.**

### R-06 Interest and late fees — confidence A
- **Section 15(2)(d)** (CBIC text): the value of supply **includes interest, late fee or penalty for delayed payment** of any consideration; **section 13(6)**: time of supply for such an addition is the date the supplier receives it. So an interest debit note carries GST at the rate of the underlying supply, raised when the interest is received.
- Interest on a separate loan is a different (exempt) service, as a Gujarat AAR held — not relevant to trade credit.
- Marunthagam: interest debit note is GST-bearing at the goods' rate, issued on receipt (PTY-29).
- Sources: CBIC section 15 text; GST Council valuation flyer; Telangana AAAR (Continental Engineering, 2022); Gujarat AAR (Shell Energy, 2022).

### R-07 Freight, insurance, packing — confidence B
- When the supplier arranges transport and charges it on the same invoice, it is generally a **composite supply** taxed at the rate of the principal supply (the goods) — Section 8(a); a Gujarat AAR held that showing freight separately does not change this.
- With goods at **several rates** on one bill there is no settled rule: options seen are proportionate allocation by taxable value, or the highest rate. Keep `billing.charges_gst` with values `principal-proportionate | highest-rate | fixed-rate`, default proportionate, CA to choose.
- Sources: GST Council composite/mixed supply flyer; Gujarat AAR (Grasim, 2019); TaxTMI and Taxguru discussions.

### R-08 Returns, credit and debit notes — confidence A/B
- Section 34: credit note for goods returned or excess value / tax; it must be declared by **30 November** after the end of the financial year of supply or the annual-return date, whichever is earlier; the supplier's tax reduction depends on the buyer reversing ITC.
- So returns must be **separate credit notes** linked to the original invoice. Marunthagam's combined distributor print (WHS-15) is a print layout over a tax invoice plus credit notes — consistent with this.
- Marunthagam: block GST reduction on credit notes after `credit_note.last_date(fy)`; allow a financial note instead.
- Sources: CBIC section 34 text; Tally and Taxguru explainers.

### R-09 Record retention — confidence A/B
- **GST (section 36, CBIC text)**: keep books and records until **72 months from the due date of the annual return** for that year; GSTR-9 is due **31 December** after the year (Rule 80), so FY 2025-26 records are kept until 31-12-2032. If an appeal, revision, proceeding or investigation is pending: one year after final disposal or the 72 months, whichever is later.
- **Drugs Rules**: registers and records ≥ **2 years** from the last entry unless otherwise provided; **Schedule H1 register 3 years**.
- Marunthagam: retention policy per record type = the longest applicable period, plus a legal-hold flag per tenant; patient data deleted after its period unless a longer hold applies (SEC-17).
- Sources: CBIC section 36 text; CBIC Rule 80; Drugs Rules (R-18).

### R-10 Rounding and odd paisa — confidence B (no law exists)
- **No GST provision** prescribes how to split an odd paisa between CGST and SGST on an invoice; section 170 rounds **tax payable or refundable** to the nearest rupee in returns. Invoice-level rounding is an accounting convention, so this can never be "researched" further — the CA simply picks the convention.
- Marunthagam: `gst.split_rounding = cgst_first | sgst_first | half_each_round` and the grand-total round-off are settings; the test vector "odd paisa" uses `cgst_first` and must be updated if the CA picks another.

### R-11 TDS 194Q, TCS 206C(1H), new Income Tax Act — confidence A/B
- **194Q**: a buyer whose turnover exceeded ₹10 crore in the previous year deducts **0.1 %** on purchases from one seller above **₹50 lakh** in the year (5 % without PAN).
- **206C(1H)** seller-side TCS on goods **does not apply from 01-04-2025** — the Finance Act 2025 inserts that proviso (Income Tax Department text), and removes the 206C(1H) carve-out from 194Q(5)(b).
- The **Income Tax Act 2025** applies from 01-04-2026 and renumbers TDS / TCS provisions. Marunthagam's `tds_section` master stores the **act version and section code** with effective dates.
- Sources: Income Tax Department, Finance Act 2025 sections 69–94; Taxguru on 194Q; Taxmann on section 393 of the Income Tax Act 2025.

### R-12 TDS on commission — confidence B
- 194H rate **2 %** from 01-10-2024 (Deloitte Budget 2024 note); threshold **₹20,000** a year from 01-04-2025 (Finance Bill 2025 text substitutes "twenty thousand" for "fifteen thousand"; enacted text to be checked). Map to the new Act's section from 01-04-2026.
- Sources: Deloitte Budget 2024 TDS note; India Budget Finance Bill 2025; Taxguru on the 194H amendment.

### R-13 MSME payments — confidence B
- Section 43B(h) (from FY 2024-25): a payment due to a **micro or small** enterprise is deductible in the year it is due only if paid within the MSMED Act section 15 time limit: **15 days** without a written agreement, agreed period **up to 45 days** with one; otherwise deductible only when paid. Medium enterprises are not covered. Late payment interest under MSMED s.16 is compound at three times the bank rate.
- Whether **traders** registered on Udyam are covered is disputed between sources — CA to decide; Marunthagam stores a per-supplier flag `msme_43bh_applicable`.
- Sources: KPMG note on 43B(h); Tally, Zoho, ClearTax explainers.

### R-14 Composition dealers — confidence B
- Traders with turnover up to **₹1.5 crore** (₹75 lakh in special-category states) may opt in; they issue a **bill of supply** with "composition taxable person, not eligible to collect tax on supplies", cannot make inter-state supplies, claim ITC or sell through e-commerce operators; tax on turnover at the notified rate (1 % for traders as commonly reported).
- Sources: GST Council composition flyer; Zoho, Busy explainers.
- Built 24-12-2026: `registration_type_rule.can_charge_tax` (false for composition and unregistered, CGST Act s.10(4) and s.32(1), see R-53) and `bill_statement`. Not built: tax on turnover (CMP-08 / GSTR-4); purchase GST of such a company still goes to input credit.
- **Wording (checked 24-12-2026, confidence B: seen through search results, the page itself not opened):** CGST Rules r. 5(1)(f), "composition taxable person, not eligible to collect tax on supplies" at the top of the bill of supply. https://taxinformation.cbic.gov.in/content/html/tax_repository/gst/rules/cgst_rules/active/chapter2/rule5_v1.00.html
- A composition company's sale to another state is refused (422 `SALES_COMPOSITION_INTER_STATE`), its invoices need no e-invoice, and its bills print the HSN (researched, decided by the AI).

### R-57 Composition returns and input credit — researched 24-12-2026, confidence B
- A composition taxpayer takes **no input tax credit** (CGST Act s.10(4)); the tax paid on purchases is cost. Built: `purchase_invoice.input_credit` is fixed at posting.
- Traders pay **0.5% CGST + 0.5% SGST** on the turnover of **taxable** supplies (CGST Rules r. 7). https://icmai.in/upload/Taxation/Courses/ACCGST_14_PPT_1308_2025.pdf · https://taxguru.in/goods-and-service-tax/all-about-composition-scheme-gst-law.html
- **CMP-08** is due on the 18th of the month after the quarter: outward supplies including exempt, inward supplies under reverse charge, tax payable, interest. https://tutorial.gst.gov.in/userguide/returns/FAQs_CMP02.htm
- **GSTR-4** is due on 30 June from FY 2024-25 (Notification 12/2024-CT), 30 April before. https://www.bdo.in/getmedia/1b8f3bdc-1e74-4aea-9007-28ad5b9471cf/Indirect-Tax-Alert_V2_BDO-India_12-07-2024.pdf
- Rate, due dates and row layout are data (`composition_return_rule`).
- **Checked 24-12-2026 (form layout, confidence A):** Notification 05/2026-CT (26-10-2026, in force 01-11-2026; gazette copy read) splits CMP-08 Table 3 and GSTR-4 Table 5 into goods (1), services (1(a)) and services through an ECO that pays the tax (1(b)); tax payable is 1 + 1(a) + 2. https://taxguru.in/wp-content/uploads/2026/10/central-tax-notification-no-05-2026-gst-rules-amended-for-2026-27.pdf
- Earlier layouts and GSTR-4 Tables 4, 6, 7, 8 read from copies of the forms (Notifications 20/2019, 31/2019): https://www.caalley.com/forms/gstforms/FORMGSTCMP-08.pdf · https://www.caalley.com/forms/gstforms/FORMGSTR-4.pdf
- CMP-08 instruction 4: negative tax is carried to the next quarter (built within one financial year). Rate and due dates stay confidence B (official rule text not read).
- Not produced: CMP-08 rows 4-5 (interest, amount paid), GSTR-4 Table 7 (TDS/TCS), 8 and 9, import of services. Table 4 is consolidated by supplier and rate (instruction 4), without invoice numbers or place of supply. (Researched, decided by the AI.)

### R-15 Inter-branch transfers — confidence A/B
- **Section 25(4)**: all registrations under one PAN, in the same or different states, are **distinct persons**. **Schedule I entry 2**: supply between distinct persons in the course of business is a supply **even without consideration** — so a transfer between branches with different GSTINs is taxable (IGST if inter-state) and needs a **tax invoice**; within the same GSTIN a **delivery challan** is used.
- **Value (Rule 28)**: open market value, else like goods; where the receiving branch can take **full ITC**, the invoice value is deemed the open market value.
- Sources: CBIC Schedule I text; GST Council "Meaning and scope of supply" flyer; CBIC FAQ (food processing).

### R-16 IMS and reverse charge — confidence B
- **IMS** went live on the GST portal on **14-10-2024**: the buyer marks each inward invoice **accept, reject or pending**; accepted ones flow to GSTR-2B "ITC available", rejected ones to "ITC rejected"; GSTR-2B for October 2024 onwards reflects these actions.
- From the **October 2025** tax period, "pending" is limited to **one tax period** and credit-note handling changed (GSTN advisories Sept–Oct 2025); a wrongly rejected invoice is re-reported by the supplier in GSTR-1A or a later GSTR-1.
- Marunthagam (GST-14): mirror accept / reject / pending on purchase bills, warn on pending older than one period, match with GSTR-2B.
- RCM cases for a pharmacy still to be listed by the CA.
- Sources: GSTN advisory on IMS (Maharashtra GST copy); Deloitte IMS note; EY alert (Sept 2025); ClearTax IMS timeline.

### R-17 Gift vouchers — confidence A
- Circular 243/37/2024-GST (31-12-2024): vouchers are **neither goods nor services**; GST arises on the underlying supply at redemption; unredeemed value (breakage) is not taxable; fees for voucher services are taxable.
- Source: GST Council copy of the circular.
- **Added 23-12-2026 (CRM-09, decided by the AI):**
  - A voucher that works only at the business that sold it, with no cash withdrawal, is a closed system instrument: RBI doesn't classify it as a payment system that needs approval (RBI Master Direction on PPIs, https://rbi.org.in/Scripts/BS_ViewMasDirections.aspx?id=12156). Confidence B: read through search summaries, not the full text. So Marunthagam's vouchers work only within the company that sold them, and a used voucher is never paid out.
  - Expiry (confidence C, one secondary source: https://www.aaptaxlaw.com/civil-law/gift-card-and-voucher-expiry-consumer-rights.html): a very short validity or terms that weren't shown can be an unfair trade practice. So the validity is a setting (12 months to start with), the slip prints the last day and the terms, a voucher can be extended, and an expired balance becomes income only when a person closes it.

### R-18 Schedule H / H1 / X — confidence B
- Rule 65(9)(a): Schedule H, H1 and X drugs are sold by retail **only on prescription**.
- H1 register (inserted by G.S.R. 588(E), 30-08-2013): a **separate register** written at the time of supply with **name and address of the prescriber, name of the patient, name of the drug and quantity supplied**, kept **3 years** and open to inspection. The patient's **address is not** in the listed particulars — Marunthagam keeps it optional.
- Other software: Vyapar's register captures doctor, patient, date, quantity, batch, expiry; Marunthagam stores the same plus prescriber address.
- Sources: G.S.R. 588(E) via Pharmexcil; Indian Kanoon copy of Rule 65; Laafon and Zivyaa H1 guides. **Pharmacist to confirm Schedule X specifics** (not found).

### R-19 Cash memo, pharmacist, licence — confidence B
- Rule 65(3): retail supply against a **cash or credit memo** with the dealer's name, address and sale licence number and a serial number (plus further particulars); carbon copy retained; the licensee declares to the licensing authority whether it keeps a prescription register or a memo book.
- Rule 65(2): prescription drugs sold under the **personal supervision of a registered pharmacist**. Printing the pharmacist's name on every bill is not shown as mandatory in the sources found — keep it a setting, default on.
- Sources: Indian Kanoon (Rule 65); Telangana Pharmacy Council guidelines; Tripura consolidated Rules. **Full list of memo particulars to be confirmed by the pharmacist.**

### R-20 Expired and damaged stock — confidence B
- Expired drugs must be kept **apart from saleable stock**, marked not for sale; disposal per the **CDSCO guidance document on disposal of expired / unused drugs (26-05-2025)** and the **Bio-Medical Waste Management Rules, 2016**; return to the manufacturer is the common route.
- No specific destruction-record rule for pharmacies was found — Marunthagam's destruction record (CMP-14) is good practice; pharmacist to confirm.
- Sources: CDSCO guidance (cdsco.gov.in); Down To Earth; Cyril Amarchand blog (July 2025).

### R-21 NPPA / DPCO ceiling prices — confidence B
- DPCO 2013: no one may sell a formulation to a consumer above the price in the current price list **or** the label price, **whichever is less**; ceiling prices are **exclusive of GST** (MRP ≤ ceiling + applicable taxes); overcharged amounts are recoverable.
- Data: NPPA publishes ceiling-price notifications (no API found); Marunthagam imports them as reference data with the notification number and date.
- Sources: Department of Pharmaceuticals DPCO notification; Vikaspedia FAQ on drug pricing; IndiaLaw analysis (2026).

### R-22 Online sale of medicines — confidence B
- The **2018 draft e-pharmacy rules were never notified**; online sale sits under the Drugs and Cosmetics Act and Rules and the Pharmacy Act, a legal grey zone with court cases. Keep OMN features (customer app, marketplaces) behind a legal sign-off and the licence + prescription checks.
- Sources: LSHTM report (July 2026); IJME articles (2025); Business Standard.
- Built as (23-12-2026, decided by the AI): each channel on `/orders/online` is off until the business confirms it has checked its licences and the law; a prescription is asked for on the order page (every order by default, always for scheduled medicines); nothing is sold online: an accepted order is a draft bill checked and billed at the counter.

### R-23 DPDP Act and Rules — confidence B
- **DPDP Rules 2025 notified 13-11-2025**, phased; most obligations, including breach reporting, reported to apply from **13-05-2027** (computed date, unconfirmed).
- Breach: intimation to the Data Protection Board **without delay** and a detailed report **within 72 hours**; affected data principals informed without delay.
- Marunthagam is the tenants' **processor**; tenants are fiduciaries. Marunthagam must notify tenants fast enough for them to meet these timelines (contract and runbook).
- Sources: dpdprules.org (Rule 7); Mondaq / Legal500 breach-notification notes.

### R-24 CERT-In directions — confidence B
- Directions of 28-04-2022 (in force 27-06-2022): report specified incidents **within 6 hours** of noticing; keep logs of all ICT systems for a rolling **180 days within India**; produce them to CERT-In on request.
- Sources: Linklaters, Khaitan & Co, Nishith Desai, KPMG notes.
- Built (18-12-2026, `/platform/security`, PLT-44 / SEC-07, awaiting `@prakalya` sign-off): the 6 hours and 180 days are rows in `security_setting` (`certin_report_hours`, `log_retention_days`), not code. A reportable incident gets a deadline of noticed time + 6 hours and shows Due / Overdue / Reported in time / Reported late; security events are kept at least 180 days (`security_event_keep_days` can't be set lower). The page tracks and reminds; Marunthagam does not file with CERT-In itself (the report is made by a person, whose reference is recorded). Which incident types are reportable is the person's call per incident (the checkbox), because the directions list types and we did not copy the list into code. Hosting of logs in India is a deployment fact (Azure Central India), not something the page can prove.

### R-25 SMS and WhatsApp — confidence B
- **Bill by SMS (built 24-12-2026, decided by the AI):** a message about the customer's own purchase is transactional / service, so it needs a registered template and no promotional text, but no marketing consent; Marunthagam therefore sends it to a named customer with a mobile number. Source: TRAI press release 11 of 2025, https://cms.trai.gov.in/sites/default/files/2025-02/PR_No.11of2025.pdf (search summary, confidence B).
- **SMS (TRAI TCCCPR 2018)**: the sender registers as a **Principal Entity** on DLT, registers **headers** (up to 11 characters) per message category and a **content template** for each message, passes PE ID, header and template ID to the telecom provider, and for promotional messages registers a **consent template** and collects consent (Digital Consent Acquisition, short code 127xxx). Unregistered messages are blocked.
- **WhatsApp**: Meta business policy requires opt-in and approved templates for business-initiated messages; costs vary by message category (NTF-08).
- Marunthagam: per-tenant DLT IDs and template IDs in settings; consent stored with source and time; opt-out honoured on every channel.
- Sources: TRAI "advice to senders"; TRAI Direction 20-08-2024; Infobip DLT guide.

### R-26 Doctor incentives — confidence B
- **NMC Registered Medical Practitioner (Professional Conduct) Regulations, 2023** (02-08-2023): doctors and their families may not receive gifts, travel, hospitality, cash, consultancy fees or honoraria from pharmaceutical or medical-device companies, or endorse drug brands.
- **UCPMP 2024** (Department of Pharmaceuticals, March 2024, extended to devices Sept 2024): no gift for the personal benefit of a healthcare professional by a pharma company or its agent.
- Marunthagam therefore does **not** build doctor commissions per medicine; doctor-wise sales reports stay for clinical and stock reasons only.
- Sources: Business Standard and Mondaq on the 2023 regulations; Medical Dialogues on UCPMP 2024.

### R-27 NDPS — confidence B
- **NDPS Rules 1985**: a "licensed chemist" needs a **separate state licence** to possess and sell essential narcotic drugs by retail; sale **only on prescription** and subject to the Drugs Rules. Psychotropic substances may be sold only in the circumstances in NDPS Rules 65-A, 66, 67 — a Drugs and Cosmetics licence is a recognised exception. Register formats differ by state.
- Enforcement shows the stakes: the Punjab & Haryana High Court upheld cancelling a chemist's licences for missing sale records, no separate H1 register and non-chronological purchase records.
- Marunthagam: NDPS sale **blocked** in the pilot (`ndps.retail_sale_enabled = false`); enabled per tenant only with the NDPS licence on file and a state-specific register template.
- Sources: NDPS Rules 1985 (Indian Kanoon / Casemine mirrors); LiveLaw (P&H HC licence cancellation); Telangana Pharmacy Council guidelines.

### R-28 Banned FDCs and recalls — confidence A
- Banned FDCs are prohibited under **section 26A** of the Drugs and Cosmetics Act by gazette notification; CDSCO keeps the list on its FDC page — latest entries seen: **16 FDCs banned 11-06-2026**, 156 FDCs (02-08-2024), 2 restricted (12-08-2024), 14 FDCs (02-06-2023), and a consolidated list of section 26A prohibitions (status 22-11-2021). No machine-readable feed: Marunthagam imports each notification as reference data (`banned_drug`, with gazette reference and date) and blocks matching items (CAT-12).
- **As built (25-12-2026):** the pharmacy records each notice against its own medicine; an active entry blocks sale and purchase of that medicine, or of the one batch for a recall. A stayed or revoked notice is lifted. **Since 30-12-2026** staff load the notices centrally and each pharmacy is shown its medicines with the same salts; strength is not compared, so the pharmacist decides. No override: a prohibition has none.
- **The list now ships loaded (30-12-2026, confidence A):** 611 notices copied from the official texts into [`section-26a-notices.csv`](../../contracts/reference-data/section-26a-notices.csv): S.O. 3068(E) to 3083(E) of 11-06-2026 (16, Gazette text); S.O. 3285(E) to 3440(E) of 02-08-2024 (156, Gazette text; press lists date them 12-08-2024, the day they were published); S.O. 2394(E) to 2407(E) of 02-06-2023 (14, CDSCO list); and from CDSCO's consolidated list (status 22-11-2021) the notices of 07-09-2018, 11-01-2019 and S.O. 815(E), plus the older notices that name a medicine or an exact pair.
- **Left out on purpose:** the notices that list marks as stayed, quashed, revoked or under review (its serial numbers 83, 91, 92, 94 to 119; fourteen of them came back in the 2023 notices above). The Delhi High Court was reported in January 2026 to have restored the ban on two glimepiride + pioglitazone + metformin products (S.O. 4471(E), 4472(E)); the same salts are already covered by other notices in the file. Also left out: rules about a class of drugs ("any other drug", "any antihistamine"), which salts cannot decide: serial numbers 2 to 7, 9 to 18, 23 to 41, 43 to 56, 60, 61, 63, 64, 66 to 70, 78, 81, 84, 87, 89, 90 and 518. The two restricted FDCs of 12-08-2024 and the etodolac + paracetamol notice of the same day could not be read. A pharmacist still checks those by hand.
- **To confirm:** companies challenged the 2024 notices in the Delhi High Court; no final ruling was found. Staff update the list when CDSCO publishes a notice or a court lifts one.
- Sources: [CDSCO FDC page](https://cdsco.gov.in/opencms/opencms/en/Drugs/FDC/); [Gazette of 15-06-2026, Goa FDA copy](https://dfda.goa.gov.in/wp-content/uploads/2026/06/16_FDC_banned_11.06.2026.pdf); [Gazette of 02-08-2024, J&K Drug Control copy](https://dfcojk.org/pdf/156%20FDCs%20Banned%20Order%20&%20Notifications.compressed.pdf); [CDSCO list of 02-06-2023](https://cdsco.gov.in/opencms/resources/UploadCDSCOWeb/2018/UploadNewsFiles/List%20of%20Prohibited%20FDC%20drugs_%2014%20FDCs_%20dated%2002.06.2023.pdf); [Bar and Bench on the restored ban](https://www.barandbench.com/news/delhi-high-court-restores-ban-on-2-fdcs-for-type-ii-diabetes-says-govt-can-ban-drugs-without-proving-harm).
- Sources: CDSCO FDC page and consolidated banned-drugs list; e-Gazette notifications; Goa FDA copy of the 2026 list.

### R-29 Depreciation — confidence C
- Income-tax depreciation uses block rates (WDV) and Companies Act uses useful lives (Schedule II); Marunthagam keeps rates per asset class as configuration. CA to supply the default table.

### R-30 Public reference data licences — confidence B
- **PIN directory**: "All India Pincode Directory" on data.gov.in (India Post), published under the **Government Open Data License – India** (reuse with attribution). **IFSC**: RBI publishes NEFT / RTGS branch lists as Excel files; community mirrors (e.g. Razorpay's) track them. Store the source and download date; check RBI's terms before redistributing. **Online IFSC lookup** (23-12-2026, ADR-0027): codes missing from the list are asked of `https://ifsc.razorpay.com/{ifsc}`, keyless; Razorpay's repository states MIT for the code and public domain for the dataset (https://github.com/razorpay/ifsc, README "License"). Answers are not stored in `ref_ifsc`; no published SLA found.
- A commercial medicine database (CAT-10) needs a written licence from its provider.
- Sources: data.gov.in pincode catalogue; RBI IFSC pages and RTGS member list; Razorpay IFSC repository.

### R-31 GSTIN verification — confidence B
- The GST portal's public taxpayer search is interactive; programmatic GSTIN verification is offered by **GSPs and verification vendors** as paid APIs (e.g. bank / payment providers' verification suites). Pick one provider with the e-invoice GSP (INT-01) to keep one contract; cache results with the check date; never store the vendor's credentials outside Key Vault.
- Sources: Cashfree GST verification page; GST portal public search.
- **Candidate tried 25-11-2026: GST verify API** (`api.gstverify.dubey.app`). Basic details (`full=false`) work without a key: legal / trade name, status, registration date and type, constitution, nature of business, e-invoice status, jurisdictions, structured address. Full details need a key (403). Unknown or wrong GSTIN → 400. Unofficial third-party service: terms, rate limits, uptime and cost to confirm before production. Spec and field map: [GSTIN_FETCH.md](../product/GSTIN_FETCH.md); live demo in Hub → Learn → Day 22.
- **Re-checked 18-12-2026 (confidence C, researched, awaiting sign-off):**
  - `api.gstverify.dubey.app` publishes **no terms of use, rate limit, uptime promise or data-source statement**. Its own OpenAPI description says: credit-based, **10 free credits for a new account**, more credits "by contacting us", credits never expire, unused credits refunded on failed calls, auth by `X-API-Key` or bearer token. Operator not identified. Source: https://api.gstverify.dubey.app/openapi.json (read 18-12-2026). Conclusion: development and demo only; keep `MENO_GSTIN_PROVIDER=none` in production, as ADR-0023 proposes.
  - **Cashfree** (candidate for the GSP route): its docs state **100 requests per minute per API key**; pricing is "contact sales", so no confirmed per-call price. Whether data is live from the GST portal and whether a Cancelled / Suspended status is distinct are **not** confirmed from public pages. Source: search results for Cashfree GST verification (cashfree.com/gst-verification), secondary only.
  - Scraper-based vendors (Apify actors and similar) are unofficial portal scrapers; rejected, as in ADR-0023 option 4.
  - Still needs a person: sandbox call with synthetic GSTINs plus one known cancelled GSTIN (Jeeva, per ADR-0023), written vendor terms on data retention (DPDP, R-23), and the GSP choice (#380).

### R-63 Patient profile on the customer: ABHA number and consent — confidence B for the number, C for the wording (lawyer to sign off)
- **ABHA number:** official ABDM / Ministry of Health material describes it as a random **14-digit** number; the grouping XX-XXXX-XXXX-XXXX is how it is printed and is not in the official text we read, so Marunthagam accepts spaces or hyphens between groups and keeps the 14 digits. It is only recorded, never verified against ABDM (no ABDM integration is built, see R-32). Sources (searched 19-12-2026): https://pib.gov.in/PressReleasePage.aspx?PRID=2017129 · https://abdm.gov.in:8081/uploads/Open_Call_for_Expression_of_Interest_28_8_2023_54610e2b49.pdf
- **Consent:** DPDP Act 2023 section 5 (notice, before or along with the request) and section 6 (consent: free, specific, informed, unconditional, by a clear affirmative action; withdrawal as easy as giving it, after which processing stops). Secondary commentary only (verbatim section 6(1) not read; the official text is the India Code PDF https://www.indiacode.nic.in/bitstream/123456789/22037/2/a2023-22.pdf). Marunthagam shows the wording of the current consent version (list `patient_consent`, row V1) before asking, records version, time and person when the box is ticked, refuses to keep any health detail without it, and erases the profile when consent is withdrawn. The wording and who may record consent on a customer's behalf are the builder's. **@prakalya / a lawyer to confirm the wording, and whether the retention of the access log after erasure is acceptable.**

### R-32 ABHA / ABDM — confidence B
- ABDM integration: build in the **ABDM sandbox**, pass the **milestone test cases** (M1 ABHA, M2 consent workflows, M3 health-data exchange as HIP / HIU), then a **web-application security audit by a CERT-In empanelled auditor** and an **NHA exit review** to receive production credentials. Health-record sharing needs the patient's consent artefact.
- Sources: ABDM HIP/HIU guidelines and sandbox guidelines (abdm.gov.in); ABDM developer forum on mandatory M1/M2 features.

### R-33 GSTR-9 — confidence B
- **Aggregate turnover up to ₹2 crore**: GSTR-9 not required (optional) — made permanent from FY 2024-25 by Notification 15/2025-CT (17-09-2025), as reported.
- **Above ₹2 crore**: GSTR-9 mandatory. **Above ₹5 crore**: GSTR-9C reconciliation also required (self-certified since FY 2020-21). Due 31 December after the year.
- Marunthagam settings: `gstr9.mandatory_above = 20000000`, `gstr9c.mandatory_above = 50000000`.
- Sources: Taxmann on CBIC exemption; CA Club India (FY 2024-25 limits); Taxguru insights on GSTR-9 / 9C.

### R-34 Service items at the counter — confidence B
- **Entry 74 of Notification 12/2017-CT (Rate)** exempts **health care services** by a clinical establishment, an authorised medical practitioner or para-medics (and ambulance transport). A retail pharmacy is not a clinical establishment by default, so services like **home-delivery charges** are taxable (generally at the rate applicable to the delivered goods if part of a composite supply, see R-07, or 18 % if billed as a separate service); consultation by a doctor attached to the shop may be exempt.
- Marunthagam: each service item has its own SAC, rate and "exempt under entry 74" flag in configuration; the CA classifies the shop's services.
- Sources: Taxguru / Taxmann analyses of entry 74; Gujarat AAAR (Baroda Medicare, 2022).

### R-35 One party as customer and supplier — confidence C
- Netting receivables against payables of the same party is an accounting set-off that needs the party's agreement (contra entry); GST invoices and credit notes stay separate in each direction. Keep one ledger with a contra voucher, CA to confirm.

### R-36 GST on licence sales — confidence B
- Software licences and SaaS subscriptions are taxed at **18 %** (unchanged by the September 2025 rationalisation). The SAC is disputed between sources (**997331** licensing services, 998434 downloads, 9983xx IT services); the CA picks one for Marunthagam's licence invoices (LIC-11).
- Sources: India Briefing on GST for SaaS; Busy SAC 997331 / 998434 pages.
- Built 2026-12-23 (researched, decided by the AI): SAC, rate and Marunthagam's GST details are effective-dated data staff enter, with no default, so nothing is invoiced until they do. Place of supply: GSTIN state, else the buyer's state on the invoice (R-54). A re-check of official pages on that day could not load them; confidence is unchanged.

### R-37 Advance tax — confidence B
- **Tax years from 1-4-2026: Income-tax Act 2025.** Section 404: advance tax is payable when the tax for the year, after tax deducted or collected, is Rs 10,000 or more. Section 408(1): 15 % by 15 June, 45 % by 15 September, 75 % by 15 December, 100 % by 15 March. Section 408(2): presumptive taxpayers (section 58) pay 100 % by 15 March. Section 408(3): what is paid up to 31 March counts as advance tax of that year.
- **Earlier years: Income-tax Act 1961**, sections 208 and 211: the same minimum, dates and shares.
- Not taken over in Marunthagam: the exemption for resident senior citizens without business income (section 403; a pharmacy has business income) and interest on late payment (sections 424 and 425, formerly 234B and 234C), so Marunthagam shows no interest amount.
- Sources (23-12-2026): [Section 408](https://www.incometaxindia.gov.in/w/section-408-6), [Section 404](https://www.incometaxindia.gov.in/w/section-404-6) and the [department's FAQ on advance tax](https://www.incometaxindia.gov.in/documents/d/guest/faq-on-advance-tax), seen only through search results because the site refused automated reading; [Taxguru](https://taxguru.in/income-tax/advance-tax-income-tax-act-2025-liability-due-dates-interest.html) (read); [Taxmann](https://www.taxmann.com/post/blog/advance-tax-income-tax-act-2025). They agree, but the primary text was not read, so the confidence stays B.
- Built 23-12-2026 (researched, decided by the AI) as effective-dated rows in `advance_tax_rule` and `advance_tax_instalment`. Marunthagam never works out the income tax: the owner enters their accountant's estimate.

## Proposed team decisions (Nitheesh accepts or changes; no outside source can decide these)

Each proposal follows common practice seen in the five products and Marunthagam's own rules. Accepting one = remove the ⚠ at the source and record "decided by Nitheesh, <date>".

### R-38 Licensing lifecycle — proposed
- **Grace**: 15 days after expiry. **Restricted mode** after grace: block new invoices, purchases, users, branches and devices; always allow sign-in, viewing, reports, exports, receipts of money, and sync of bills made before grace ended (never strand data — matches LIC-06).
- **Invoice limit**: **soft** — warn the owner at 80 % and 100 %, never block a counter mid-sale; upsell instead.
- **Certificate lifetime**: 7 days, renewed on every online sign-in / sync (offline shops keep working a week).
- **Reminders**: 30 / 15 / 7 / 1 days before expiry, in-app + email + WhatsApp.
- **Renewal / upgrade**: a renewal starts the day after the current licence ends (no lost days); an upgrade starts immediately with pro-rata credit of the unused part of the old plan; no stacking beyond one future licence.
- Practice seen: Marg and VarthagamSoft sell yearly AMC renewals; eVitalRx annual plans with upgrades.

### R-39 Below-cost and mark-up — proposed
- **Warn** when a line's mark-up is below the item's minimum; **block** a sale below landed cost unless the user holds `sales.below_cost` and enters a reason (near-expiry clearance is the common legitimate case). Every override appears in the exception report (RPT-18).

### R-40 Suggested PTR — proposed
- Suggested PTR = MRP ÷ (1 + GST %) × (1 − retailer margin %); default margin **20 %** for branded ethical medicines, a separate default for generics and OTC, all per category in configuration. The supplier's bill always wins; a deviation over a configurable % is highlighted (PUR-09).

### R-41 Expiry claim basis — proposed
- A per-supplier term (PTY-14) with options: % of PTR (default 100 %), replacement in kind, or credit note at the supplier's rate; claim window in months before / after expiry. Commercial, so no default beyond "100 % PTR, claim up to 3 months after expiry" until the pilot distributor confirms.

### R-42 Counter returns without a bill — confidence A for the GST part, B for the consumer part, C for the shop policy (researched 30-12-2026, decided by the AI)
- **No GST can be taken back.** CGST Rules 2017, rule 53(1A)(g): a credit note under section 34 must carry the number and date of the tax invoice (or bill of supply) it corrects. Read in the [CBIC rules PDF](https://cbic-gst.gov.in/pdf/01012020-CGST-Rules-2017-Part-A-Rules.pdf), text as on 01-01-2020 (A). So a return without its bill is settled by a note with zero GST that stays out of the GST returns; the tax already paid on the sale is lost.
- **Defective goods are different.** Consumer Protection Act 2019, section 2(47)(viii): refusing to take back *defective* goods within the time on the bill, or thirty days when it says none, is an unfair trade practice ([text](https://indiankanoon.org/doc/117738049/)) (B). It says nothing about good medicines brought back without a bill, so taking those back is the shop's choice. The app does not stop a shop from settling a defect another way.
- **Drugs Rules 1945:** a text search of the CDSCO copy (2022) found no rule on a retailer taking medicine back from a patient. Not finding one is no proof that none exists (C). A state drug control office may say more.
- **What was built (policy, C, so OFF by default):** setting `returns.no_bill_allowed`. When on: only schedule OTC with no prescription mark (`meno.returns.sales.no-bill-schedules`), no cold storage, not expired, declared sealed; the batch was sold over the counter by the same branch in the last `returns.no_bill_days` days (default 7) and no more than was sold less what came back; the refund is the lower of the last price paid and the MRP; a person with `returns.sales.nobill` (owner, branch manager) posts it.
- **Known limit:** the same goods could be returned once without the bill and again with it, because nothing ties the first return to that bill. The fraud alert `RETURN_NO_BILL` counts these returns per person.

### R-43 Security certification timing — proposed
- Built (18-12-2026): `security_certification` rows ISO27001, VAPT and ASVS_L2 with status, target and last dates; VAPT next-due = last + `vapt_interval_days` (365). Nothing here claims a certificate: the status is whatever staff record.
- ISO 27001 **readiness** (policies, risk register, controls evidence) by the end of P6; **certification audit** when the first enterprise customer contract requires it; VAPT by a CERT-In empanelled auditor before the Standard tier.

### R-44 Hosting — proposed
- Pilot on the current Azure student plan (single VM) with offline billing as the safety net; an ADR for paid managed PostgreSQL with PITR and a second-region backup **before the first paying customer**.

### R-45 Accessibility — decided
- WCAG 2.1 **AA** for web and desktop (ENTERPRISE_READINESS §9).
- **PLT-42 statement (22-12-2026, confidence B):** the public page states the target (WCAG 2.1 AA) and the real position, not a claim: partly conforming, no independent audit yet, with the gaps listed. All of it is configuration (`meno.platform.accessibility.*`), so "fully conforms" or "audited" is never in code. Checked in CI: contrast of the colour tokens (`packages/ui/tests/contrast.test.ts`; some pairs fail 4.5 to 1 and are listed as known gaps) and accessible names on the public pages. No statutory format for a private business is claimed and no legal rule was needed to build this (decided by the AI, from R-45).

### R-46 Drug reference and medicine data — proposed
- openFDA stays **reference only** (salt-level, US label disclaimer). The Indian product source (CAT-10 / INT-11) is chosen in P2 after Prakalya's 100-bill hit-rate test; until a written licence exists, Marunthagam ships without a bundled medicine database and relies on purchase imports.

- **CAT-10 bundled seed (18-12-2026, confidence C, ships OFF with no data):** searched for open Indian medicine data. Found only community compilations: [junioralive/Indian-Medicine-Dataset](https://github.com/junioralive/Indian-Medicine-Dataset) (about 254,000 brands with composition, manufacturer, price; the repository is labelled MIT but names no original source, so the licence of the underlying data is unproven), three Hugging Face copies with no licence stated ([revooda](https://huggingface.co/datasets/revooda/indian-pharma-data), [dmedhi](https://huggingface.co/datasets/dmedhi/indian-medicines), [Hindi-Gemma](https://huggingface.co/datasets/Hindi-Gemma/India-Medicines)), and official lists that are generic or price-only (PMBJP generics annexure on PIB; NPPA ceiling prices, no open licence found on data.gov.in). None gives a written right to bundle brand data in a commercial product, so Marunthagam bundles none. Built as configuration: provider `seed` loads a CSV the operator may use (`MENO_MEDICINE_SEED_FILE`), recording its source on every row. Second check (18-12-2026): read the junioralive repository itself. Its README lists the fields (id, name, price, manufacturer, pack size, composition) and a private MongoDB example, but names no original source or collection method; the LICENSE is MIT in the uploader's name for the compilation only, which cannot grant rights the uploader never had in the underlying brand and price records. A Mendeley Data hit ([x594wrcw9j](https://data.mendeley.com/datasets/x594wrcw9j/1), CC BY 4.0) turned out to be a medicinal-plant dataset, not drug brands. So the internet cannot confirm a licence for any Indian brand dataset; a written grant from a data owner (or a licensed provider such as DrugDB on its paid plan) is still needed. Awaiting @prakalya / lawyer (R-30) before any file is bundled or enabled for customers.
- **INT-10 openFDA (18-12-2026):** built as a port + adapter, off by default (`MENO_OPENFDA_PROVIDER=none`); reference only, with the US-label disclaimer to be shown wherever a screen uses it (CAT-21).

### R-47 Tamil Nadu specifics — confidence C; pharmacist sign-off required
- Reviewed the official Tamil Nadu Drugs Control Department legislation and application pages on 2026-12-18. The legislation page links to the Drugs and Cosmetics Act and Rules (amended through 2016) and the NDPS Act; the applications page lists Form 19C for Schedule X licensing. These pages do not establish Tamil Nadu-specific H1 / Schedule X / NDPS register formats, an inspection checklist, licence renewal cycle, or bill-print requirements. This limited review does not establish that no state-specific requirements exist.
- Do not infer state-specific fields or enable NDPS retail sales from this evidence. Obtain written pharmacist / TN Drugs Control Department confirmation and store approved requirements as state configuration before enabling.
- Sources: [TN Drugs Control Department — Legislation](https://drugscontrol.tn.gov.in/legislations.html); [TN Drugs Control Department — Applications](https://drugscontrol.tn.gov.in/download_application.html); [India Code — Drugs and Cosmetics Act and Rules](https://www.indiacode.nic.in/handle/123456789/2409?view_type=browse&sam_handle=123456789/1362).

### R-48 Drug inspection pack — proposed (pharmacist to confirm)
- One export (CMP-11): drug licences and expiry, pharmacist registration, H1 / X registers for the period, purchase bills of scheduled drugs, stock statement of scheduled drugs, expired-stock segregation and destruction records, chain-verification report (SEC-01).

### R-49 Distributor marketplace — proposed
- Post-pilot (P7), only after MKT-03 ERP-to-ERP ordering works with real distributors; needs commercial agreements, not just software.
- Built 2026-12-23 (decided by the AI; a product decision, no tax or drug-law rule is involved and no outside source was needed): distributors on Marunthagam are live; the others are compared by the price list they send or the agreed rate contract, which needs no partner agreement. The best offer is the lowest cost per pack received, free packs included, after offers known to be short of stock. A price list counts for `meno.purchase.offers.valid-days` (7) unless it states a date. ⚠ stays: a live connector to a distributor's own system needs that distributor's agreement and API.

### R-50 GST rate change roll-over — proposed (CA to confirm)
- Tax follows the **time of supply**: invoices dated on or after the effective date use the new rate, whatever the purchase rate was. Drafts and open orders are re-priced on that date; stock bought at the old rate keeps its cost; MRP re-stickering prompts are shown where the label MRP changes. This matches how the September 2025 change was applied.

### R-51 Default chart of accounts — proposed (CA to confirm)
- Keep CHART_OF_ACCOUNTS.md (Tally-style primary groups, 43 system ledgers) as the default; the CA reviews the stock write-off entry, free-goods cost and round-off group before P5.

### R-52 AI assistant and an external LLM provider — proposed (lawyer to confirm; provider terms not yet researched)
- Proposed until the lawyer and the provider review say otherwise: the assistant is **off by default**; the owner turns it on after a notice naming the provider, what is sent and why (DPDP: notice, purpose limitation); no patient, prescription, doctor, register or customer contact data is ever sent; party names only on a separate opt-in; Marunthagam stores only redacted messages, 90 days by default.
- To research before P7 build (Jeeva, Nitheesh): Groq's current terms on retention, use of API data for training, processing region and data processing agreement; repeat for any alternative provider. Record the outcome in ADR-0017.
- Sources: DPDP Act 2023 (notice, consent, processor obligations); provider terms ⚠ to be read at build time.

## Still team decisions (no outside source can answer)

Licensing grace length and restricted mode, invoice-limit type, certificate lifetime, ISO 27001 timing, pricing of plans, mark-up block policy, suggested-PTR convention, expiry-claim basis per distributor (a commercial term), reminder days. Nitheesh decides; the rules list keeps them under "Team decision".

### R-53 GST on a purchase from an unregistered or composition supplier — proposed (CA to confirm)
- A person who is not registered must not collect any amount as tax (CGST Act s.32(1)); a composition taxpayer must not collect tax from the recipient (s.10(4)). Marunthagam therefore records no GST on a purchase invoice from such a supplier. Which registration types may charge is data (`party_registration_type.can_charge_tax`, V202612141200); without a registration type, a supplier with no GSTIN is treated as unregistered.
- Not covered: reverse charge on purchases from unregistered persons (s.9(3) / 9(4)), which Marunthagam does not compute.
- Sources (searched 14-12-2026, confidence B: several secondary reproductions of the bare Act agree; the CBIC page was not readable): https://taxinformation.cbic.gov.in/content/html/tax_repository/gst/acts/2017_CGST_act/documents/Central_Goods_and_Services_Tax_Act__2017_28-September-2022.html · https://indiacode.nic.in/bitstream/123456789/15689/5/A2017-12.pdf
### R-54 Place of supply of goods — proposed (CA to confirm)
- For goods, the place of supply is where the goods are when their movement ends, on delivery to the recipient (IGST Act s.10(1)(a)); with no movement, where they are at delivery (s.10(1)(c)). Marunthagam takes the recipient's state from their GSTIN, else the state on their record, else the branch's own state for a counter sale. Same state as the branch = CGST + SGST, else IGST. Not covered: third-party "bill to ship to" supplies (s.10(1)(b)), SEZ, overseas and other-territory cases.
- Sources (searched 15-12-2026, confidence B: a CBIC / GST Council flyer and several consistent secondary notes; the statute text itself was not retrieved): https://www.gstcouncil.gov.in/sites/default/files/e-version-gst-flyers/51_GST_Flyer_Chapter21.pdf · https://cbic-gst.gov.in/hindi/pdf/e-version-igst-fliers/eflier-IGST-23062017.pdf

### R-55 Compensation cess on a line — proposed (CA to confirm)
- Where a medicine's tax row carries a cess %, it is charged on the same value as GST (Compensation Cess Act s.8: for an ad valorem cess the value is determined under CGST s.15) and shown separately; it is not split into CGST and SGST. Composition taxpayers do not collect it. Which rows carry cess is data (`tax_rate.cess`). Nearly all medicines have none.
- For an MRP that already includes GST and cess, Marunthagam back-calculates at GST % + cess % and splits the tax in the proportion GST : cess: the builder's reading, to be confirmed by the CA, so the vectors stay `draft`.
- Sources (searched 15-12-2026, confidence B: the Act's definition and a fragment of s.8(2) read via secondary reproductions): https://www.indiacode.nic.in/bitstream/123456789/7772/1/gst-compensation-to-states-act.pdf · https://www.gstcouncil.gov.in/sites/default/files/e-version-gst-flyers/Compensation%20Cess-050819.pdf

### R-57 Discount-cap composition and approval — confidence C (business sign-off pending)
- The official NPPA homepage currently presents IPDMS information and draft retail-price calculation updates, but does not state a rule for item/category/party discount caps, how role caps combine, or when an above-cap discount may be approved. No public source located establishes this commercial policy; this is not a legal conclusion.
- Marunthagam's proposed minimum-cap composition and approval-required result therefore remain ⚠ unconfirmed. Keep `pricing.discount_caps_enabled` off until Prakalya confirms the rule; the endpoint does not itself approve or post a sale.
- Source checked 18-12-2026: https://www.nppa.gov.in/en (primary regulator source reviewed; it does not resolve this policy). Confidence C because no source addresses the composition / approval question.

### R-56 E-way bill transport mode and vehicle type options — confidence B (@prakalya to sign off)
- The e-way bill asks for a **mode of transport** and, for road movement, a **vehicle type**. Modes: **Road, Rail, Air, Ship** (coded 1, 2, 3, 4 in the NIC e-way bill interface; some integrations also show a fifth "in transit" value, not used here). Vehicle types: **Regular** (`R`) and **Over Dimensional Cargo** (`O`, ODC: a single indivisible load above the limits of rule 93 of the Central Motor Vehicles Rules, 1989; validity is one day per 20 km instead of one day per 200 km). For rail, air and ship the transporter ID and transport document number / date replace the vehicle number.
- Marunthagam: the options are platform reference rows (`lookup_option` lists `transport_mode`: ROAD, RAIL, AIR, SHIP, and `vehicle_type`: REGULAR, ODC), never code; the official numeric / letter codes are for the future e-way bill export to map. They are what PTY-26 (default transporter, mode and vehicle type on a supplier or customer) offers. **Because the confidence is below A, the whole defaults feature is the tenant setting `party.transport_defaults`, OFF by default** (Settings, group Stock); turn it on once the values are signed off. Marunthagam only prepares and exports e-way bill data; it does not file or generate an e-way bill.
- Sources (searched 18-12-2026, confidence B: the official NIC master-codes page https://docs.ewaybillgst.gov.in/apidocs/master-codes-list.html answered 403 to our fetch, so the codes were taken from several consistent secondary sources that quote it): https://docs.cleartax.in/cleartax-docs/e-waybill-api/e-waybill-api-reference/e-waybill-json-api-reference/multi-vehicle-e-waybill · https://www.zoho.com/inventory/api/v1/ewaybills/ · https://authbridge.com/knowledge-centre/insights/eway-bill-over-dimensional-cargo · https://cbic-gst.gov.in/pdf/18062019-FAQs-EwayBill-Faq.pdf (CBIC FAQ, links to the NIC pages). **CA / Prakalya to confirm against the NIC master codes list.**

### R-58 Column names in exports of Marg, TallyPrime, BUSY, Vyapar and GoFrugal — confidence C (@prakalya to sign off)
- None of the five publishes the column headings of its export. Marg's help pages say an item list can be exported to Excel (F10, Export) with details such as MRP, rate, company name and salt name, but not the headings; BUSY's FAQ says there is no fixed format and each BUSY field is mapped to a column by the person (another FAQ says field names must match, so it disagrees with itself); Vyapar and GoFrugal hand out their template only inside the application (Vyapar: Import Items, Import From Excel; GoFrugal: Tools, Master Migration, Load Config); TallyPrime documents the import side (for example "Parent Group Name" with the aliases "Under" and "Parent Name") and sample Excel files, not an export layout.
- Marunthagam therefore reads another program's file by **alias rows** (`import_source`, `import_source_alias`, migration V202612181500): per source and import type, extra header names for our columns. The aliases are the builder's best reading of the names these products use, not a copy of a real export. Everything stays configuration; a header that matches nothing is ignored with a warning, and the dry run, review and approve are unchanged, so a wrong alias shows up as an error row, never as bad data.
- Ships **off**: tenant setting `imports.sources_enabled` (group "Data import" on the Settings page), default false. Outstanding bills and ledger openings got their own alias rows later (V202612181600, V202612181700). Not built: reading their native files (Marg DAT, Tally XML), and a field mapper screen for unknown headings (the purchase import wizard, `/purchase/import`, is the model).
- Sources (searched 18-12-2026, confidence C: no source lists the headings): https://care.margcompusoft.com/Question.aspx/31599/1/null · https://busy.in/faqs/data-conversion/master-import-export/7/ · https://help.tallysolutions.com/tally-prime/import-data/download-sample-excel-files-with-data-for-import · https://vyaparapp.in/videos/how-to-import-batches-through-excel · https://community.gofrugal.com/portal/en/kb/gofrugalretaileasyoncloud/tools/master-migration/articles/item-master-migration-11-5-2026 . **Prakalya: check the aliases against a real export from each product, then switch the setting on for pilot businesses.**


- Addendum 18-12-2026 (purchase bill files, INT-04): a web search found no published column layout for a named distributor's bill file. Marg documents an import where the format is set per party (Transaction Import, XLS/DBF/CSV/PDF bill import) and, for one path, requires the bill to be exported from Marg itself; GoFrugal describes saving a distributor template once. A third-party extraction vendor reports nine to twelve columns per line depending on the distributor's software, with discounts printed before and after or net only. So Marunthagam ships no named layouts (photos and scanned PDFs are now read with an in-browser OCR so the distributor's own file is not needed): the purchase import wizard keeps one saved column mapping per supplier, and offers a blank CSV with our own columns. Confidence C. Sources: https://care.margcompusoft.com/marg-book/bills/183602/9/what-is-the-process-of-purchase-import-from-csv-in-marg-books · https://community.gofrugal.com/portal/en/kb/gofrugalretaileasy/purchase-management/purchase-import/articles/faqs-purchase-import · https://invoicedataextraction.com/blog/india-pharma-distributor-invoice-batch-expiry-extraction

### R-59 Opening bills, ledger openings and the Dr = Cr check — confidence C (@prakalya to sign off)
- These are data-entry rules of our own, not statutory ones: nothing is filed and no tax is computed from them. Searched 18-12-2026 for a published standard for opening-balance migration; found only general accounting practice (an opening trial balance must have equal debits and credits; party-wise outstanding bills are carried forward with bill number, date and due date), no authority that fixes more. So the rules below are the builder's reading, confidence C.
- Rules as built: a supplier's bill is Cr and a customer's or retailer's is Dr; a party's opening balance is the sum of its imported bills; bills never stack on a hand-typed balance; the bill date is not in the future and the due date is not before it; a ledger account has a unique code and name and an import never changes an existing one; the groups are the `ledger_kind` option list (configuration, V202612181700); the Dr = Cr check adds party openings to ledger accounts, shows the difference and never forces it; stock value is entered as a ledger line.
- Why they are not behind a switch: they only reject or accept rows of a file the person reviews and approves, and every file is dry-run first. The permissions (`party.opening.manage`, `accounting.opening.view` / `.manage`) are role data, so an owner can narrow them. The column names of other programs stay behind `imports.sources_enabled` (off, R-58).
- To confirm: the group list, whether an opening Dr = Cr difference should block go-live (today it only warns), and who may import ledger openings.

### R-62 Alert evaluators: who is told and how often — confidence C (@prakalya to sign off)
- These are product rules of our own, not statutory ones: no law fixes who in a pharmacy hears about a low-stock line or a late device. They are the builder's reading of how a pharmacy works, so confidence C and nothing is filed or computed from them. The numbers (days, hours) are not here: they are the business's own alert rules (`alert_rule`, defaults and ranges as in `alert_rule_type`).
- Rules as built: **who** is told is a permission, never a role name (low stock: `inventory.lowstock.view`; near expiry: `inventory.stock.view`; credit overdue: `party.outstanding.view`; licence expiry: `tenancy.firm.manage`; device not synced: `sync.device.manage`), so an owner narrows it by changing role permissions. **How often**: expiry and licence alerts fire once per batch / licence and end date (a licence gets a second, critical notice once it has expired); low stock, overdue bills and silent devices repeat once per ISO week while the problem lasts. Stock on hand for the low-stock alert counts ACTIVE batches only (blocked and recalled stock cannot be sold). A bill is overdue when due date + the rule's days is today or earlier. A device that never synced counts from its registration. A first run is spread over several hourly runs by a per-run cap (`meno.notification.alerts.max-per-source`, 200).
- Credit overdue watches only the opening bills brought in by import (R-59); credit-sale invoices and receipts do not exist yet, so nothing settles a bill and a bill keeps reminding weekly until an import corrects it. Sales invoices join once their outstanding exists.
- Switches: `meno.notification.alerts.enabled` and `.cron` (default hourly at minute 15, Asia/Kolkata); each business's own on / off and number are its alert rules and its people's mutes (ADM-04). Not behind an off-by-default setting: the alerts are in-app notices only, change no data and can be switched off per rule.
- No external source: searched nothing statutory because none applies. **Prakalya: confirm the recipients per alert, the weekly repeat, and whether a retailer's overdue bill should also tell the salesperson who owns the account.**
- Ships **off**: the tenant setting `imports.opening_ledger_enabled` (group "Data import", default false, V202612181800) must be on before the Outstanding bills and Ledger opening balances imports are offered, uploaded or re-run (400 `IMPORTS_TYPE_OFF` otherwise). The permissions (`party.opening.manage`, `accounting.opening.view` / `.manage`) are role data. The column names of other programs stay behind `imports.sources_enabled` (off, R-58).
- To confirm: the group list, whether an opening Dr = Cr difference should block go-live (today it only warns), and who may import ledger openings.

### R-60 Schedule H1 register: particulars and recording from a sale - confidence C (@prakalya to sign off)
- Searched 18-12-2026. Rule 65 of the Drugs and Cosmetics Rules, 1945 (as read on a CDSCO-hosted text quoted on Indian Kanoon) has a **separate register** for Schedule H1 supplies, written at the time of supply, with the prescriber's name and address, the patient's name, the drug and the quantity supplied. The search did **not** return the retention period (3 years stays as in R-18, B) and does **not** confirm that manufacturer, batch and expiry are H1 register particulars: batch and expiry appear in the labelling sub-rule, and a state pharmacy council guideline lists batch number for the Schedule X register.
- Marunthagam therefore shows manufacturer, batch and expiry of each supply as **extra columns** (they are already stored on the prescription lines, as Vyapar's register has them, R-18); they are information, nothing is blocked or required by them beyond what capture already asks. Retention stays the schedule's stored years, nothing is deleted.
- Recording from a sale: `compliance.api.ScheduleRegisterRecorder.record(...)` captures the register entry (the prescription record linked to the sale) once per sale and schedule. Counter billing is not built, so nothing calls it yet. The rule that a bill must hold a register entry (blocking a sale) stays unbuilt until the schedule's "register required" choice is confirmed in Drug classification, so the recorder is a call, not a gate.
- Sources: https://future.indiankanoon.org/doc/196956471/ · https://cdsco.gov.in/opencms/en/Acts-and-rules/Drugs-Rules/ · https://pharmacycouncil.telangana.gov.in/pdf/Regulations/Guidelines.pdf
- To confirm: the full H1 register particulars, whether manufacturer / batch / expiry are required, and the retention period.

### R-61 Validity period of a prescription — confidence C (@prakalya to sign off)
- Searched 18-12-2026 (two searches, Drugs and Cosmetics Rules, 1945, Rule 65): **no period after which a prescription for Schedule H, H1 or X stops being valid was found.** Rule 65 says what a valid prescription is (written, signed with the usual signature and dated by the prescriber, 65(10)), that it is not dispensed more than once unless the prescriber states it may be (65(11)), that Schedule X needs a duplicate of which the licensee keeps one copy for two years (65(9)), and, from a secondary source, that Schedule H1 sale records are kept three years. None of these is an expiry. Some states or professional bodies may set one; none was found.
- So no number is law in the code. The prescription gate checks age only while the tenant setting `compliance.rx_validity_enabled` is on (default **off**) and uses `compliance.rx_validity_days` (default 180, 1 to 3650: a starting value, not a legal figure) counted from the date written on the prescription. A prescription with no date is refused while the check is on (`COMPLIANCE_PRESCRIPTION_DATE_MISSING`).
- The other gate rules are not about time: a prescription is required only where the pharmacy recorded `rx_required` on the medicine or its schedule (Drug classification page), never where it is unconfirmed; one prescription is linked to one sale; it must belong to the billing branch. Those follow Rule 65 and the existing register rules.
- Sources (confidence C: secondary only, no primary text of a validity period): https://cdsco.gov.in/opencms/resources/UploadCDSCOWeb/2022/drug_rules/Drugs%20Rules,%201945.pdf · https://lawbhoomi.com/regulation-of-prescription-medicines/ · https://future.indiankanoon.org/doc/190749773/
- To confirm: whether the pharmacy's state sets a period, and the number to use.

### R-63 MSME payment limits and TDS on purchases — confidence B (@prakalya and the CA to sign off)
- Researched 19-12-2026. **MSMED Act 2006 s.15:** a buyer pays a micro or small supplier within the agreed period, which can be at most **45 days** from the day of acceptance and only with a written agreement; without one, within **15 days**. Late payment carries interest (s.16, a multiple of the bank rate, compounded monthly). **Income Tax s.43B(h):** an amount owed to a micro or small enterprise past that limit is deductible only in the year it is paid. Sources are consistent secondary commentary ([KPMG note on s.43B(h)](https://assets.kpmg.com/content/dam/kpmg/in/pdf/2024/06/boards-imperative-in-implementing-clause-h-under-section-43b-for-msmes.pdf), [Tally](https://tallysolutions.com/accounting/section-43b-h-msme-payment-rules-compliance/), [ClearTax](https://cleartax.in/s/section-43bh-of-income-tax-act)); one source says the provision moves to s.37(2)(g) of the new Income-tax Act from 1-4-2026, **not verified against the official text**.
- **Built as configuration:** `party.msme_default_days` (15), `party.msme_max_days` (45), and the whole report behind `party.msme_tracking_enabled` (OFF). The day of acceptance is taken as the bill date (the real acceptance date is not recorded). The report says what is late; it computes no interest and no tax effect. Medium enterprises are not protected by s.15 and are left out.
- **TDS 194Q:** 0.1% on the part of purchases from a resident seller above ₹50 lakh in a year, by a buyer whose turnover exceeded ₹10 crore the year before ([Income Tax Department](https://www.incometaxindia.gov.in/w/tds-on-purchase-of-goods)). Only the **section list** (`tds_section` lookup) and the "TDS applies" flag are stored on a party: no TDS is calculated or deducted anywhere yet. A missing-PAN higher rate is a secondary-source claim, not used.
- Reminder days (7, 3, 0) are the builder's default, chosen per party; not a legal figure.

### R-64 UPI ID shape and WhatsApp reminders — confidence C (@prakalya to sign off)
- Researched 19-12-2026. **UPI ID (VPA):** a name, `@`, and a handle that the bank assigns. No NPCI primary document was found; payment apps and gateways agree on lower-case letters, digits and `.` `-` `_` in the name, but disagree on its length (3 to 60, or up to 256) and on the total (35, 45 or 100) ([Paytm](https://paytm.com/support/upi/upi-id-format-rules-valid-structure), [Razorpay](https://razorpay.com/docs/payments/payment-methods/upi.md), [PhonePe](https://business.phonepe.com/articles/upi-id-meaning-what-it-is-format-and-examples-explained)).
- **Built as shape only:** the database and the API refuse an ID that is not `name@handle` in lower case (name 2 to 64 characters of letters, digits, `.` `_` `-`; handle 2 to 32 letters or digits). Nothing says the ID exists or belongs to the holder: only the bank can. The ID is never used to pay anyone automatically.
- **WhatsApp:** Meta's guidance says a payment reminder fits the Utility template category, and a business can only start a conversation with an approved template ([Meta, template categories](https://developers.facebook.com/docs/whatsapp/updates-to-pricing/new-template-guidelines/)). Whether and how consent must be recorded in India was **not confirmed from a Meta or regulator page**; a vendor says explicit opt-in is required ([D7 Networks](https://d7networks.com/whatsapp-business-api/whatsapp-message-templates/payment-templates/)).
- **Built conservatively:** a WhatsApp reminder goes only when the person who set it ticked that the customer agreed (`whatsapp_opt_in`, a DB CHECK), only to a customer (never a supplier), only when a provider is configured (`meno.whatsapp.provider`, `none` by default, so it sends nothing today), and with the template named in `meno.party.payment-reminder.whatsapp-template`. No provider adapter exists yet: it needs the business's own WhatsApp Business account and approved template.
- Email and SMS reminders follow the same rule: customers only, after commit, and only when the channel is configured. Email uses the customer's main contact email. Overdue reminders repeat every N days (1 to 90, set per party) and stop after `party.reminder_overdue_max_sends` (4).
- Re-checked 19-12-2026: the [BHIM UPI guide](https://www.bhimupi.org.in/PDF/bhim/ipo_upi.pdf) caps a whole UPI ID at 45 characters, other sources say 100 to 256, and name-length figures differ (3 to 60 or 1 to 100). Sources still conflict and no NPCI circular was found, so the check stays a loose shape check and confidence stays C. WhatsApp opt-in before a business-started message is repeated by many third-party guides, not by Meta's own policy text read here. Sign-off by @prakalya is still needed; this note is research, not sign-off.

### R-65 Expiry and breakage returns a distributor accepts from retailers — confidence C (@prakalya to sign off)
- **Question:** RET-05 says a wholesaler accepts expiry and breakage returns from retailers "per policy". How near expiry, or how old a bill, may a return be?
- **Searched 19-12-2026** (CDSCO draft Good Distribution Practices, Business Standard on chemists and a manufacturer disputing expired drugs, pharmacy-software vendor articles, GST articles on returning time-expired goods). No law or regulator fixes a window. A vendor article says most Indian distributors take back batches with 30 to 90 days left; a retailer article says distributors often refuse close-to-expiry returns and have their own terms. No source gives a breakage-claim deadline in days. Time-expired goods go back under a delivery challan under GST (secondary source).
- **Built as configuration, OFF by default** (Settings, group "Returns and claims"): `returns.retailer_expiry.enabled`, `.days_before` (90), `.days_after` (90), `returns.retailer_breakage.enabled`, `.days` (7). The numbers are placeholders for the owner to set; the API refuses a return outside them, and refuses the type entirely while its switch is off. A claim is a record: no stock moves and no credit note is posted.
- **To confirm:** Prakalya, with a distributor's written return policy, confirms the usual windows and whether breakage is counted from the bill date or the delivery date.

### R-66 E-invoice IRN on the printed bill, and the UPI payment link in the bill's QR — confidence C (@prakalya to sign off)
- Researched 19-12-2026. **E-invoice (CGST Rule 48(4)):** a notified taxpayer reports the invoice to the Invoice Registration Portal (IRP), which returns an Invoice Reference Number (IRN), an acknowledgement number and date, and a digitally signed QR code; the bill must carry them, and a QR the business draws itself does not count (the signed one is printed as returned). Rule 48(5): an invoice not issued this way by a notified person is not treated as an invoice. Sources: [West Bengal tax department e-invoice pamphlet](https://comtax.wb.gov.in/GST/GST_Forms/e_invoice_pamphlet_English.pdf), [GST e-invoice FAQs](https://comtax.wb.gov.in/GST/e-invoicing/GST%20e-invoice%20System%20-%20FAQs%20-%20Version%201.3%20Dt.%2011-11-2020.pdf).
- **IRN shape:** one non-official source says a 64-character SHA-256 hash of supplier GSTIN, document type, number and financial year; no official technical text was found. **Built as shape only:** `sales_invoice.einvoice_irn` accepts exactly 64 hexadecimal characters and never without its signed QR (CHECKs in V202612191520). If the NIC specification differs, change that one CHECK before WHS-06 writes real values. Nothing writes these columns yet; the print page shows the IRN block only when they are filled. Marunthagam prepares and validates e-invoices; it never claims to file them.
- **UPI payment link:** `upi://pay?pa=<VPA>&pn=<payee name>&am=<amount>&cu=INR&tr=<reference>&tn=<note>` from the NPCI UPI linking specification (only third-party copies of v1.6, 2017, found; `pa` and `pn` mandatory, `am` mandatory for a dynamic link, `cu` INR only, `tr` for dynamic links). Built with the bill's rounded net total at two decimals and the bill number as reference and note; no QR when the tenant has no UPI ID (`invoice.upi_id`, shape rule R-64) or the total is zero. Sources: [UPI linking specifications 1.6](https://studylib.net/doc/27265723/upi.linking.specs-ver-1.6), [NPCI circular on deep-linking compliance](https://www.npci.org.in/PDF/npci/upi/circular/2017/Circular%20on%20Non%20compliance%20of%20UPI%20apps%20to%20Deeplinking%20specs%20Circular%2037%20%201.11.2017.pdf).
- To confirm: the IRN length and character set against the NIC e-invoice schema; the current NPCI linking specification.

## GST input tax credit set-off order (DSH-05)

- Answer: integrated-tax credit pays integrated tax first, then central and state tax in any order and proportion, and is used up before the others; central credit pays central then integrated tax; state credit pays state then integrated tax; central and state credit never pay each other.
- Source: CBIC Circular 98/17/2019-GST, 23 April 2019 (rule 88A, sections 49, 49A, 49B of the CGST Act), https://gstcouncil.gov.in/sites/default/files/2024-06/circular-98-17-2019-gst.pdf, read 2026-12-20. Confidence A. Cess credit pays only cess: GST (Compensation to States) Act s. 11 (confidence B, not re-read).
- Built as: `gst_credit_utilisation` (effective-dated reference table).

## Self-service trial on the Plan step (PLT-14)

- Answer: no statute sets a free-trial length. The trial is 14 days by default, configurable (`meno.subscription.trial.days`, 1 to 90) and can be switched off (`meno.subscription.trial.enabled`). A business may start a trial only if it has no plan, may switch plans while on a trial without extending the dates, and may not change a paid plan itself. The plan's edition must equal the business's edition or be BOTH (ONBOARDING.md step 12). A plan below current users or branches is refused.
- Source: `docs/product/ONBOARDING.md` step 12 (competitor trials of 7 to 14 days); no official source applies. Read 2026-12-21.
- Confidence: C (builder's decision). Shipped as configuration; no sign-off awaited.
- Built as: `SubscriptionProperties` (`meno.subscription.trial.*`), `PlanSelectionService`.

## Devices and bills-a-month limits warn, never block (PLT-14)

- Answer: users and branches stop at the plan limit (already built). Devices and posted bills a month only warn at 80% and at the limit. Blocking a counter sale would stop a pharmacy at the till, and a bill made offline reaches the server after the fact, so a hard stop could not be honoured anyway. The warning share is `meno.subscription.trial.warn-percent`.
- Source: `docs/architecture/LICENSING.md` leaves these rules unconfirmed; `docs/architecture/OFFLINE_SYNC.md` (offline billing must keep working). No official source applies. Read 2026-12-21.
- Confidence: C (builder's decision), shipped as configuration; a harder rule can be added later without schema change.
- Built as: `PlanSelectionService.meters`.

## Home dashboard figures, windows and highlights (RPT-01, DSH-08, ANX-05)

- Answer: no statute defines these. Decided: "today" is the India date; collected = amount handed over at the bill (tendered less change) plus customer receipts of the day; credit sales = bills less what was handed over; net sales = sales less posted credit notes; margin = value before GST less batch cost over bills whose cost is fully known (otherwise not available, never shown as profit); low stock = at or below the reorder level; fast-moving = most units in 30 days; slow-moving = in stock and no sale for 60 days; a highlight appears when month to date moved 30% or more against the same days of last month and the earlier amount was at least 1000; at most 4 highlights.
- Source: `docs/product/ROLES_AND_DASHBOARDS.md` (widget list, margin gated), `docs/architecture/CALCULATIONS.md` (reorder, expiry); the numeric windows have no official source (the 30% comes from the example in FEATURES.md ANX-05). Read 2026-12-21.
- Confidence: C (builder's decision). Shipped as configuration (`meno.reporting.home.*`), nothing blocks on sign-off.
- Built as: `HomeDashboardProperties`, `HomeDashboardService`.

## Platform analytics: revenue estimate, windows, support sessions (DSH-09, PLT-15)

- Answer: no statute defines these. Decided: revenue shown = list price / plan duration (months) for each business on a paid, not-ended plan, per currency, labelled an estimate (payments and licence sale invoices do not exist yet); trials earn nothing; "ending soon" 30 days, "trial ending" 7 days, "stuck in set-up" 7 days after sign-up, "near a limit" 80 % of any plan limit, top 5 by bills this month. A support session is read-only, 30 minutes at most and never longer than the owner's grant; every call is written to `support_access_event`, which the owner reads. Support access to personal data should be consented and logged (DPDP Act 2023 purpose limitation and security safeguards; Marunthagam's own rule in `docs/security/SECURITY.md`).
- Source: `docs/product/FEATURES.md` (PLT-15, DSH-09), `docs/architecture/LICENSING.md`, tenancy `AGENTS.md` (consent and event contract); DPDP Act 2023 ss. 4, 8 (read 2026-12-21, summary level). The numeric windows have no official source.
- Confidence: C (builder's decision). Shipped as configuration (`meno.platform.analytics.*`, `meno.support.*`); nothing waits on sign-off.
- Built as: `PlatformAnalyticsService`, `SupportSessionService`, `SupportSessionFilter`.

## Account statements: sending channels and limits (PTY-13)

- Answer: a statement is a business document, not a promotional message, but WhatsApp only lets a business start a conversation with an approved template and only to a person who opted in (WhatsApp Business Messaging policy); the DPDP Act 2023 asks for purpose limitation and consent for personal data use. Decided: WhatsApp is sent only to a party whose opt-in is recorded (the payment-reminder rule's WhatsApp opt-in) and carries a template with the period and closing balance, never the file; email goes to the party's primary contact email with the PDF attached; no address is stored, only a masked hint; a statement over 5,000 entries is refused; amounts print as `Rs` because the standard PDF fonts have no rupee sign.
- Source: WhatsApp Business Platform policy (template messages, opt-in) and DPDP Act 2023 ss. 4 to 6 read at summary level, 2026-12-22; the 5,000-entry and `Rs` choices have no official source.
- Confidence: B for the opt-in rule (consistent sources), C for the limits. Configuration `meno.reporting.statement.*`; WhatsApp stays off until the business sets up a provider (`meno.whatsapp.provider`).
- Built as: `StatementService`, `StatementProperties`.

## Chain indents and branch stock transfers (PUR-20, INV-08 core)

- Answer: no statute defines an indent. Decided: an outlet's indent is internal (no GST); each line is handled once, by purchase order, transfer or decline; stock moves between branches of one business only as ledger rows (TRANSFER_OUT / TRANSFER_IN), earliest expiry first, never expired, blocked or recalled batches; a transfer may send less than asked, never more. A transfer between two GST registrations of the same person is a supply that needs a tax invoice or delivery challan (CGST Act s. 25(4) and Schedule I item 2 treat distinct-registration branches as distinct persons; same-registration branches inside one state are not a supply). That statutory document is NOT built here and the transfer carries no tax: it is for the Stock transfer page (INV-08), where the rule stays ⚠ until confirmed.
- Source: CGST Act 2017 s. 25(4), Schedule I (read at summary level, 2026-12-22); the min / max suggestion and the 60-day need-by window have no official source.
- Confidence: C (builder's decision) for the operational rules, B for the GST note. Configuration `meno.purchase.indent.*`; nothing waits on sign-off.
- Built as: `IndentService`, `StockTransferService`.

## Party self-registration links (PTY-33)

- Answer: no statute defines a registration link. Decided: the party is created only after staff approval; the link is one-time and works 14 days (configuration `meno.party.registration.ttl`); only the token hash is stored; the party's GSTIN is not trusted until staff approve through the Add customer rules (format, check character, state, duplicate). Personal data (names, phone, email) is collected for the stated purpose of adding the party as a customer (DPDP Act 2023 s. 4 to 6, purpose limitation and notice); the form tells the party who will see the details. The link is not sent on WhatsApp because no opt-in exists for a party that is not yet recorded.
- Source: DPDP Act 2023 read at summary level, 2026-12-22; the 14-day lifetime has no official source.
- Confidence: C (builder's decision) for the lifetime, B for the consent point. Nothing waits on sign-off.
- Built as: `PartyRegistrationService`, `PartyRegistrationProperties`.

## Approval workflows (PLT-19)

- Answer: no statute defines an internal approval. Decided: segregation of duties as good internal-control practice (the person who asks does not approve unless the owner allows it); strictly above the owner's value needs approval; the rule is OFF until the owner sets it (no default threshold in code); every request, decision and rule change is audited. The Companies Act 2013 s. 143(3)(i) auditor's report on internal financial controls makes such controls relevant but sets no amount.
- Source: Companies Act 2013 s. 143(3)(i) read at summary level, 2026-12-22; no source for any threshold.
- Confidence: C (builder's decision). Nothing waits on sign-off.
- Built as: `ApprovalService`, `ApprovalGate`.

## Discount and return approvals (PLT-19, POS-21, RET-06)

- Answer: no statute sets a discount or return approval. Decided: a discount above the person's limit is allowed for one bill only, after a different person with the decide permission approves, up to the percent approved, and every request and decision is audited; a return above the owner's value needs a second person before it is acted on (rule off until the owner sets a value). The approval is tied to the bill's own client id so an offline-created bill keeps it.
- Source: none (internal control choice); confidence C.
- Built as: `ApprovalService.requestDiscount`, `ApprovalGate.approved`.

## Stock transfer delivery challan (INV-08)

- Answer: goods moved between branches of one GSTIN are not a supply (CGST Act s. 7 needs a supply to another person) but travel with a delivery challan (CGST Rules r. 55: consecutive serial number up to 16 characters, date, consignor and consignee name, address and GSTIN, HSN, description, quantity, taxable value, place of delivery). Branches with different GSTINs are distinct persons (s. 25(4), Schedule I item 2): the transfer is a supply and needs a tax invoice. Decided: every transfer prints as a challan numbered from the sending branch's STF series; the value is quantity x purchase rate; no tax is shown on a challan; a transfer between two different GSTINs shows a warning that a tax invoice is needed (so the ⚠ on INV-08 stays for that part). E-way bill generation is not built.
- Source: CGST Act 2017 ss. 7, 25(4), Schedule I; CGST Rules 2017 r. 55, read at summary level, 2026-12-22.
- Confidence: B. Nothing waits on sign-off.
- Built as: `StockTransferService.detail`.
- Built 30-12-2026: the tax invoice between two GSTINs. Value is the batch's purchase rate (CGST Rules r.28 second proviso: the invoice value is deemed the open market value where the recipient is eligible for full input tax credit, R-15); a recipient without full credit is refused. Copies: original, duplicate for transporter, triplicate for supplier (r.48(1)). The recipient's credit is counted only after the goods are received (s.16(2)(b)). Decided by the builder: cancel only in transit and in the same month. ⚠ CA to confirm the valuation choice.
- Checked again 30-12-2026: [CBIC valuation rules](https://cbic-gst.gov.in/valuation-rules.html) (updated 21-09-2026) still say so; [TaxGuru on r.28](https://taxguru.in/goods-and-service-tax/gst-rule-28-supply-distinct-related-persons.html) reads it the same way. The other permitted basis, 90% of the recipient's selling price, is not offered. A CA's confirmation for the business is still advised.

## Closing stock value (INV-15)

- Answer: accounting standards allow FIFO and weighted average, never LIFO, and stock is carried at the **lower of cost and net realisable value** (AS 2, Ind AS 2, ICDS II).
- Source: [ICAI notes on AS 2](https://live.icai.org/bos/vcc/pdf/AS_2.pdf), [ClearTax on Ind AS 2](https://cleartax.in/s/indian-accounting-standards-ind-as-inventories-2), [Tally's FIFO example](https://tallysolutions.com/inventory/fifo-method-in-inventory-valuation-with-a-practical-example/), read 30-12-2026.
- Confidence: B for the methods; the 12 worked examples in `contracts/test-vectors/inventory/valuation.json` are ours and no CA has checked them.
- Built as: `stock.valuation_method` (batch cost, weighted average, FIFO). It values at **cost**; a write-down to net realisable value (short-dated or damaged stock) is a journal entry the accountant makes. ⚠ not automatic.

## Stock inward / outward vouchers (IJX-01)

- Answer: free goods and samples received from a company are a movement of stock at nil or no cost; stock given out as samples, own use or a donation leaves the books. Decided: the voucher only moves stock through the ledger (no accounting entry, free goods carry cost 0), expired stock can't be received, outward lines use active unexpired batches, and a reversal gives back exactly what moved. GST: goods given away free can be a supply (CGST Act s. 7 and Schedule I item 5 treat a gift above Rs 50,000 in a year to a related person as a supply; business gifts or free samples are generally addressed under input tax credit reversal s. 17(5)(h): goods disposed of by way of gift or free samples), so the ITC on samples given out may have to be reversed. That reversal is not computed here: it stays with the GST features (⚠, confirm with the tax adviser).
- Source: CGST Act 2017 ss. 7, 17(5)(h), Schedule I, read at summary level, 2026-12-22.
- Confidence: B for the ITC note, C for the voucher rules. Nothing waits on sign-off.
- Built as: `StockVoucherService`.

## Stock reallocation (INV-22)

- Answer: no statute sets when stock is "non-moving" or how much a branch should hold. Decided (configuration `meno.inventory.reallocation.*`): short expiry is the near-expiry window already used by Marunthagam (90 days, CALCULATIONS.md section 18); non-moving is no sale at the branch for 90 days; a branch's demand is its sales of the last 30 days and it is offered 30 days of it; stock goes to the head office when no branch sells it. A transfer between two GSTINs is a supply (see the stock transfer entry): the transfer screen flags it.
- Source: none (inventory practice); confidence C. Nothing waits on sign-off.
- Built as: `ReallocationService`.

## Physical stock count (INV-09)

- Answer: periodic physical verification of stock is required by accounting practice and, for drugs, by the Drugs and Cosmetics Rules records (stock must match the registers); no rule fixes a frequency or a tolerance. Decided: a count compares the shelf with a snapshot, posts only counted differences, applies them to the live balance (so concurrent sales stay valid), refuses a post that would drive a balance below zero, and is final once posted (a correction is a stock adjustment); counting and posting are separate permissions (segregation of duties). The value of a difference is quantity x landed cost and is shown; the accounting entry for it is not built.
- Source: none statutory for the frequency or tolerance; Drugs and Cosmetics Rules, 1945 (stock registers) read at summary level, 2026-12-22.
- Confidence: C. Nothing waits on sign-off.
- Built as: `StockCountService`.

## Dead and slow-moving stock (INV-13)

- Answer: no law or standard fixes when stock counts as dead or slow-moving; pharmacy practice treats stock with no sales for a period (commonly 6 months) as dead, and obsolescence provisions are an accounting judgement. Decided: DEAD = no sale for 180 days and held that long; SLOW = more than 180 days of cover at the last 90 days' sales rate; both are configuration (`meno.inventory.non-moving.*`) and can be tried per request. Value is at landed cost; no accounting entry or provision is made.
- Source: no statutory source; general inventory-management practice (ageing analysis), read at summary level, 2026-12-22.
- Confidence: C. Nothing waits on sign-off.
- Built as: `NonMovingService`.

## ABC ranking (ANX-02)

- Answer: ABC analysis is a standard inventory-control method (Pareto) with no statutory cut-offs; common practice is A = first 70 to 80 percent of consumption value, B = next 15 to 20, C = the rest. Decided: A under 80 percent, B under 95 percent (cumulative share before the item), configurable (`meno.inventory.abc.*`); the measure is consumption at landed cost or quantity.
- Source: general inventory-management practice (ABC / Pareto analysis), read at summary level, 2026-12-22.
- Confidence: C. Nothing waits on sign-off.
- Built as: `FastMovingService`.

## Stock aging buckets (INV-16)

- Answer: no law fixes aging buckets; inventory ageing reports conventionally group by 30 / 60 / 90 / 180 / 365 days, and pharmacy expiry management by days left (the repo's expiry windows are 30 / 60 / 90). Decided: inward buckets 30, 60, 90, 180, 365 days; expiry buckets Expired, 30, 60, 90, 180 and beyond; both configuration (`meno.inventory.aging.*`).
- Source: general inventory-management practice (stock ageing analysis), read at summary level, 2026-12-22.
- Confidence: C. Nothing waits on sign-off.
- Built as: `AgingService`.

## Stock reservation (INV-17)

- Answer: no statute governs internal stock reservation; it is an inventory-control practice (available-to-promise = on hand - reserved). Decided: reserve by medicine and branch; confirmed orders and held bills reserve automatically (quantity plus free quantity) and release on cancel or discard; manual holds are refused beyond what is available and can carry an expiry date (up to 90 days, configurable); automatic claims are recorded even when over-reserved and flagged, so counter billing is never blocked by a held bill.
- Source: general inventory-management practice (available to promise), read at summary level, 2026-12-22.
- Confidence: C. Nothing waits on sign-off.
- Built as: `StockReservationService`, `StockReservations` facade.

## Quotations / estimates (POS-19)

- Answer: a quotation or estimate is not a tax invoice and creates no GST liability; GST is charged on the invoice issued at supply (CGST Act s.31, time of supply s.12), so a quotation is kept outside the sales ledger and takes its own series (QT), never an invoice number. Decided: validity 7 days by default and at most 90 (configuration), no stock reservation, priced when made but billed at the then price, tax and stock; cancelled or expired quotations stay on record.
- Source: CGST Act 2017 s.31 (tax invoice at supply), general trade practice for quotations, read at summary level, 2026-12-22.
- Confidence: B for "not a tax document", C for the validity limits. Nothing waits on sign-off.
- Built as: `QuotationService`.

## Retailer orders inbox (WHS-01)

- Answer: no statute governs how a distributor takes orders; an order is a commercial record and creates no tax liability until invoiced. Decided: orders that came in by phone or WhatsApp are the incoming retailer orders (configurable list of order sources), shown newest first with drafts to confirm first; confirmation runs the existing credit-limit check.
- Source: general wholesale practice; none statutory, 2026-12-22.
- Confidence: C. Nothing waits on sign-off.
- Built as: `SalesOrderService.list` with `incoming` / `source`.

## Order fulfilment, partial invoicing and backorders (WHS-02)

- Answer: GST law allows an invoice for each consignment: where goods are supplied in parts, a separate tax invoice may be issued for each part, each at its own time of supply (CGST Act s.31 and the Invoice Rules); so an order can be invoiced in several instalments. A backorder is a commercial record, not a tax one. Decided: each partial fulfilment is its own posted invoice, nothing is invoiced above what the order holds (paid and free counted apart), the pick list suggests earliest expiry first, and the shortfall stays pending until stock arrives or the backorder is cancelled with a reason.
- Source: CGST Act 2017 s.31 (invoice per supply), read at summary level, 2026-12-22.
- Confidence: B for per-consignment invoicing, C for the pick and carry-over rules. Nothing waits on sign-off.
- Built as: `OrderFulfilmentService`.

## Counter closing and cash denominations (POS-14)

- Answer: no statute prescribes the shift procedure; it is cash-control practice (open with a float, count by denomination, reconcile to the expected cash, explain a difference). Denominations in circulation in India: notes of Rs 500, 200, 100, 50, 20, 10 (and the Rs 5, 2 and 1 notes and coins; coins of Rs 1, 2, 5, 10); the Rs 2000 note was withdrawn from circulation by the RBI from 19 May 2023 but remains legal tender, so it is listed last. The list is configuration (`cash_denomination`), not code.
- Source: Reserve Bank of India press release on withdrawal of Rs 2000 banknotes (19 May 2023), read at summary level, 2026-12-22.
- Confidence: B for the denominations, C for the shift rules (a note is required for any difference). Nothing waits on sign-off.
- Built as: `CashShiftService`.

### R-67 Responsible disclosure: security.txt, response times, safe harbour (SEC-16) — confidence B for the file, C for the safe-harbour promise
- **security.txt (22-12-2026, confidence B):** RFC 9116 (IETF, April 2022, <https://www.rfc-editor.org/rfc/rfc9116>; IANA field registry <https://www.iana.org/assignments/security-txt-fields/security-txt-fields.xhtml>). The file is plain text served at `/.well-known/security.txt` over https; `Contact` and `Expires` are the fields every file needs, `Expires` should be less than a year ahead, and `Canonical`, `Policy`, `Acknowledgments`, `Encryption` and `Preferred-Languages` are optional. The search results confirmed the field list and the Canonical rule; the "Contact and Expires required, under a year" wording is from the RFC text as known to the builder and was not re-read in full. Built so the API generates the file on each request, with `Expires` = today + `validity-days` (180, allowed 30 to 365), so it never goes stale; with no contact or no public address it answers 404 instead of serving a half file.
- **Response times (confidence C, builder's numbers):** acknowledge in 3 days, confirm or reject in 7 days: configuration (`meno.platform.disclosure.acknowledge-days` / `triage-days`). Fix targets are not new numbers: the page shows the patch days of `security_severity` (critical 7, high 30, medium 90, low 180; SECURITY.md control 21), so the promise outside equals what the findings register tracks inside.
- **Safe harbour (confidence C, ships OFF):** a promise not to take legal action is a legal commitment of the business. The paragraph is written (modelled on common disclosure policies) but shown only when `MENO_DISCLOSURE_SAFE_HARBOUR=true`. A lawyer should read it first (R-30 list); nothing waits for that, the page works without it.
- **Hall of fame:** credits are staff-entered, shown only when published, and only for a fixed issue; the name and link are shown only because the reporter agreed. A bug bounty is not built (the feature says "later").
- Decided by the AI; FYI comment on the Hub card.

### R-68 Public status page and maintenance notice period (ADM-16) — confidence C
- **No statute applies (22-12-2026):** no Indian law or CERT-In direction was found that prescribes a public status page or a notice period for planned maintenance; the 72-hour notice is the product promise in FEATURES.md ADM-16, not a legal rule. The search was generic (status page practice); no single authoritative source was read.
- Built as configuration: `meno.platform.status.maintenance-lead-hours` (72, allowed 1 to 720), `banner-hours` (72), `history-days` (90). The API refuses to publish planned maintenance that starts sooner than the notice period; an emergency is an incident, which has no notice period.
- Incidents and maintenance are staff-written, never automatic; nothing is published unless a person publishes it. A lawyer may want to review SLA wording before the page is linked from a contract (R-30 list); the page makes no uptime promise.
- Decided by the AI; FYI comment on the Hub card.

## Wholesale invoice: e-invoice threshold, charges, combined bill (WHS-06, DOC-06, WHS-15)

- E-invoice (WHS-06): e-invoicing (an IRN and a signed QR from the invoice registration portal) is mandatory for a registered person whose aggregate turnover in any year since 2017-18 exceeds Rs 5 crore, from 1 August 2023 (CGST Rules, rule 48(4); an invoice without an IRN is not an invoice, rule 48(5)); it applies to B2B supplies. The limit is configuration (`einvoice.threshold_crore`, 5), and e-invoicing ships OFF (`einvoice.enabled`) behind a provider port; only a TEST provider exists and its IRNs are not registered anywhere. A later reporting time limit (30 days for the highest turnover band) was not confirmed from a primary source and is not built. Source: Notification 10/2023-Central Tax (10 May 2023), gstcouncil.gov.in/node/4365, read 2026-12-22. Confidence A for the threshold and IRN rule, C for the reporting limit.
- Charges (DOC-06): freight, insurance and packing billed with the goods form part of the value of supply (CGST Act s.15(2)(c)); the GST on them follows the supply: the rate of the principal supply, or the highest rate when the goods have several rates (mixed supply, s.8). Decided: `billing.charges_gst` defaults to the highest line rate, with "No GST" as the tenant's choice. Confidence B.
- Combined distributor bill (WHS-15): a presentation of the tax invoice, its credit notes (CGST Act s.34, issued as separate documents with their own numbers and reported separately) and replacement lines, netted for the payment. The tax documents are not merged. The netting is the builder's rule; ⚠ CA to confirm. Confidence C.
- Built as: `WholesaleInvoiceService`, `EInvoiceProvider`, `SalesInvoiceService.create` (charges).

## Distributor pricing: margin rules and company discounts (PRC-03, PRC-11)

- Answer: no law prescribes how a distributor works out its selling rate or trade discount. GST is charged on the transaction value (CGST Act s.15), so a rate or discount agreed before or at supply and shown on the invoice reduces the taxable value; a drug's selling price may not exceed its printed MRP (the Drugs (Prices Control) Order and Legal Metrology rules for the maximum retail price). Decided: rates and discounts are defaults that fill a new order line and are shown on the invoice; a rate is never above the MRP; PTR / PTS are expressed as MRP less a percent, or cost plus a percent.
- Source: CGST Act 2017 s.15 and general trade practice (PTR / PTS), read at summary level, 2026-12-22.
- Confidence: B for "never above MRP" and the effect on taxable value, C for the rule precedence (item over manufacturer over all, explicit rate over rule). Nothing waits on sign-off.
- Built as: `PricingRuleService`, `PriceRuleMaths`, `DistributorRateService`.

## Reserved stock at the counter (INV-17)

- Answer: no statute or drug rule governs internal stock reservation; it is an inventory-control practice (available = on hand - reserved). Decided: whether a counter bill may sell reserved stock is a tenant setting `stock.reserved_blocks_sale`, OFF by default, so billing behaviour does not change until the pharmacy chooses.
- Source: general inventory-control practice (available-to-promise); no legal source. Date 2026-12-23. Confidence: C, ships OFF as configuration. Nothing waits on sign-off.

## Cash refunds in the counter shift (POS-14)

- Answer: no statute prescribes the till reconciliation; it is cash-handling practice that cash given back for a return reduces the cash that should be in the drawer. Decided: a posted sales credit note settled as REFUND, at the shift's branch and inside its window, reduces expected cash (the refund is assumed paid in cash); other settlements do not.
- Source: general retail cash-management practice; no legal source. Date 2026-12-23. Confidence C, a default of the day-end report only (nothing posted changes). Nothing waits on sign-off.

## Challan cases (parcels) and the POD register (WHS-20)

- Answer: no statute prescribes a packing slip per case or a proof-of-delivery register for a pharmacy distributor; they are dispatch practice (the delivery itself is evidenced by the consignee's acknowledgement, and the L.R. / consignment note for goods sent by road). Decided: cases are recorded on the delivery challan while it is packed, each holding challan lines within the packed quantity; acknowledgement = who received the parcels and when, recorded on delivery; the register lists dispatched challans awaiting or acknowledged. No file upload of a signed copy.
- Source: general distribution practice; no legal source. Date 2026-12-23. Confidence C; defaults of internal documents only (nothing posted or taxed changes). Nothing waits on sign-off.

## Delivery tracking: when a shipment is late (WHS-05)

- Answer: no statute sets a delivery time for a distributor's own challans; lateness is an internal service measure. Decided: a challan still packed, or dispatched and not acknowledged, for `meno.sales.challan.late-after-days` days (default 3) is flagged late. Display only; nothing posted changes.
- Source: general dispatch practice; no legal source. Date 2026-12-23. Confidence C. Nothing waits on sign-off.

### R-69 E-way bill workflow: threshold, Part A / Part B, validity, cancellation, bulk JSON (WHS-07) — confidence B (threshold, validity, cancellation), B for the JSON field names
- Researched 23-12-2026. **Threshold:** Rule 138 CGST Rules: a registered person moving goods of consignment value **more than ₹50,000** must furnish the e-way bill details; for movement **within one state** the state may set its own limit (some use ₹1 lakh). **Validity** (Rule 138(10), current): regular cargo **1 day up to 200 km and one more day for every further 200 km or part**; over-dimensional cargo 1 day per 20 km. **Cancellation:** on the portal within 24 hours of generation, only if the goods were not moved or not as declared, and not once verified in transit (Rule 138B). The old 100 km / 300 km slab table on some pages is superseded.
- Bulk upload: the e-way bill portal takes one JSON file with many bills (Generate Bulk → Upload & Generate); the field names (`userGstin`, `supplyType` O/I, `subSupplyType`, `docType`, `docNo`, `docDate` dd/MM/yyyy, `fromGstin` … `toStateCode`, `totalValue`, `cgstValue` … `totInvValue`, `transMode` 1 to 4, `transDistance`, `transporterId`, `transDocNo`, `transDocDate`, `vehicleNo`, `vehicleType` R or O, `itemList` with `hsnCode`, `quantity`, `qtyUnit`, `taxableAmount`, tax rates) are taken from consistent secondary sources; the official Excel / JSON template on the portal answered no fetch. **CA / Prakalya to confirm against the portal's current template.**
- Marunthagam: only **prepares, validates and exports** the data (statutory honesty, rule 15); it never generates or cancels a bill on the portal. The person generates it on the portal and records the 12-digit number, date and validity in Marunthagam; cancelling on the portal is recorded the same way. The threshold is the reference table `eway_threshold` (effective-dated, amount ₹50,000 from 01-04-2018); **state-specific intra-state limits are not loaded** (not confirmed), so the central limit applies everywhere and the screen says so. The Rule 138 annexure exemptions (goods that need no bill) are not modelled: the person decides; the screen says so.
- Sources: https://gstcouncil.gov.in/sites/default/files/e-version-gst-flyers/51_GST_Flyer_Chapter18.pdf · https://cbic-gst.gov.in/ewaybill-rules.html · https://www.taxmann.com/post/blog/e-way-bill-limit · https://docs.cleartax.in/cleartax-docs/e-invoicing-api/e-invoicing-api-reference/cleartax-e-invoicing-apis-xml-schema/bulk-generate-e-waybill-for-non-irn-documents · https://tallysolutions.com/gst/bulk-eway-bill-generation-format/

## Replacement of returned goods instead of a credit note (RET-07)

- **R-70 (researched 22-12-2026, confidence B):** under GST a replacement is a fresh outward supply, so it goes out on a new tax invoice (the combined distributor bill shows it in its own "Add replacement" section, WHS-15). Raising a credit note (CGST Act s.34) for the returned goods and also invoicing the replacement is double treatment in practice: a return is either credited or replaced. Whether the supplier should still issue a credit note for the returned goods' tax when the replacement is invoiced is debated in secondary sources, so the document trail is left to the CA (⚠ CA to confirm).
- Sources: CBIC CGST Act s.34 text (taxinformation.cbic.gov.in, section34_v1.00), practitioner commentary (taxguru.in, tallysolutions.com GST credit-note guides), read at summary level.
- Built as: `ReplacementService`. Marunthagam tracks the promise and the invoice the replacement went out on; the quantity promised never exceeds the quantity returned, so one return is not both replaced and credited. It posts no credit note and moves no stock or money (the replacement invoice does). The time limit of s.34 is not modelled here.

## Posting rules and the default ledger mapping (ACX-17, ACC-04)

- Answer: no statute fixes which ledger a sale or purchase posts to; the Companies Act / ICAI practice only requires double entry and a chart that fits the business. Decided: the platform default is the mapping the engine already used (sale to Sales and the output tax ledgers, purchase to Purchase and the input tax ledgers, return to Sales Return / Purchase Return, interest to Interest Received); a business may change a part from a date (today or later, so history is not rewritten); posting is refused when no rule applies rather than guessing a ledger. A CA should confirm the template (CHART_OF_ACCOUNTS.md).
- Source: double-entry practice, Companies Act 2013 s.128 (books of account), GST accounting heads; no single source for a mapping. Date 2026-12-23. Confidence C: it is configuration, the defaults reproduce the earlier behaviour, nothing posted changes. Nothing waits on sign-off.

## Cheque management: cheque books, leaves and the leaf print layout (ACC-16)

- Answer: the RBI's CTS-2010 standard fixes the security features, size and field positions of cheque forms that banks print for clearing; the exact millimetre layout differs by bank and was not readable from the sources found (RBI circular of 22-02-2010 and the NPCI CTS-2010 guidance note list the specification in an annex). Decided: the leaf layout is configuration, not code: the platform seeds two generic starting layouts and a business changes or adds layouts (positions in mm, date style) after a test print on its own leaf; the app prints the variable fields only (date, payee, amount in words and figures, "A/c Payee" crossing), never the bank's pre-printed MICR band or security features. Cheque books are a run of leaf numbers per bank account, a number is never reused (cancelled and void leaves stay with a reason), a cheque is written for today or a post-dated day up to 365 days ahead (a cheque is valid for three months from its date in India, which is the bank's rule at presentment, not enforced here), the limits (200 leaves per book, maximum amount) are configuration.
- Source: RBI CTS-2010 notification (https://website.rbi.org.in/documents/87730/39016390/SCFR220210.pdf, not fully read), NPCI CTS-2010 implementation note (https://www.npci.org.in/PDF/cts/notified-documents/CTS_2010_Standards_Implementation_Guidance_Note.pdf). Date 2026-12-23. Confidence C: layouts ship as starting points to be tuned; nothing posted or financial changes. Nothing waits on sign-off.

### R-71 Bank charge of a bounced cheque billed to a customer: GST (ACC-14) — confidence C
- Answer: CBIC Circular 178/10/2022-GST (3 August 2022) says a fine for cheque dishonour is not consideration for tolerating an act, so no GST. Some advance rulings on lenders' bounce charges held the opposite (the lender tolerates the act of dishonour). No ruling was found for a seller recovering the charge from a customer. Marunthagam bills the charge as a plain debit to the customer without GST, only when the business turns `payment.bounce_charge_enabled` on; it is OFF by default.
- Source: [BDO note on Circular 178/10/2022-GST](https://bdo.in/en-gb/news/2022/gst-from-payment-for-not-serving-notice-period-to-cheque-dishonour-cbic-clears-the-air), [Tax Guru on cheque dishonour charges](https://taxguru.in/goods-and-service-tax/gst-cheque-dishonour-charges-salary-forfeiture-late-payment-fee-cancellation-charges.html); the circular text itself was not read. Date 2026-12-23. Confidence C (circular general, rulings conflict). Researched, decided by the AI; a CA should confirm before the setting is turned on.
- Also decided (builder's choices, no source needed): the bounce reasons are the usual bank return reasons (a lookup list a business can extend later); a customer is flagged after `payment.bounce_flag_after` bounces (default 1).
### R-70 Privileged access: hardware-key sign-in, elevation, two-person rule, break-glass (SEC-06) — confidence C
- Question: what Marunthagam must enforce for platform staff beyond a password, and which of it is on from day one.
- Answer: no statute fixes this for a SaaS vendor. Decided from ISO/IEC 27001:2022 Annex A 8.2 (privileged access rights), NIST SP 800-63B (phishing-resistant authenticators: FIDO2 / WebAuthn) and the usual break-glass practice (sealed credentials, short session, alert, after-the-fact review). Built as configuration: `privileged_setting` and `privileged_action` (effective on the next request).
- Decided: all three switches (hardware key at sign-in, elevation before a privileged action, a second person for a destructive one) ship OFF. Turning one on is refused unless it cannot lock staff out (a key owned by the actor and WebAuthn configured; at least two active staff to approve). Defaults 60 min elevation, 480 max, request lapses after 24 h, approval usable for 60 min, break-glass session 30 min, key challenge 300 s. A break-glass use is a CRITICAL alert, always needs a reason (10 to 300 characters) and a review by someone else.
- Source: ISO/IEC 27001:2022 Annex A 8.2, NIST SP 800-63B section 5.1.7, W3C WebAuthn Level 2. Date 2026-12-22. Confidence C: a design choice, not a rule. Nothing waits on sign-off.

## Rate-difference (financial) credit and debit notes (ACC-15)

- Answer: under GST a credit note (s.34 CGST Act) reduces and a debit note increases the taxable value or tax of an earlier invoice; a price difference after supply is adjusted by a note that refers to the original invoice, and the tax adjustment follows the invoice's rate and place of supply, so no stock or goods return is involved. Decided: a note is raised against one posted invoice, takes its GST at that invoice's own rates (a rate not on the invoice is refused) split CGST + SGST or IGST like the invoice, may not take more value at a rate than the invoice had (less live notes), needs a reason, is posted when made and cancelled (never edited) with a mirror voucher; the books use discount ledgers for the difference. The time limit of s.34(2) (a credit note must be declared by 30 November after the financial year, or the annual return date, whichever is earlier) and the Rule 53 note format and GSTR-1 reporting are not enforced here: GST filing is prepared elsewhere and never claimed (AGENTS.md rule 15).
- Source: CGST Act 2017 s.34 and CGST Rules 2017 r.53 (https://cbic-gst.gov.in, general reading; not re-read for this change). Date 2026-12-23. Confidence B for the principle (original rate and invoice reference), C for the caps and the ledgers (configuration, nothing posted changes). Nothing waits on sign-off.

## Period lock (PLT-23)

- Answer: the Companies Act 2013 (s.128 and the Accounts Rules) requires books to be kept and edit logs of accounting software that cannot be disabled (MCA proviso to Rule 3(1), audit trail from 1 April 2023); closing a period is the usual control that makes a filed return or an audited month stable. Decided: a company's books can be locked for a date range (not the future, at most a year at a time, no overlap with a range still locked); inside it nothing is posted, back-dated or reversed; unlocking needs a separate permission and a reason, keeps the lock as history and is audited; the check sits where vouchers are written so no screen can bypass it. Stock-only documents are not blocked yet.
- Source: MCA notification on the audit trail proviso to Rule 3(1) of the Companies (Accounts) Rules, 2014 (general reading, not re-read for this change). Date 2026-12-23. Confidence C for the exact shape (ranges, limits), nothing posted changes. Nothing waits on sign-off.

## Journal, contra, receipt and payment vouchers (ACX-01)

- Answer: double-entry bookkeeping requires every entry to balance (total debit = total credit) and every voucher to carry a date, a number and a narration; the Companies Act 2013 (s.128, Accounts Rules 2014) requires books on the accrual double-entry system with an audit trail. Tally-style voucher types are practice, not statute: a journal for non-cash adjustments, a contra for cash <-> bank movement, a receipt voucher (money in) and a payment voucher (money out). Decided: those four kinds with the ledger rules above, a reversal (mirror voucher with a reason) instead of editing or deleting, numbers from the branch's series, and no use of customers' or suppliers' own ledgers (their balances come from invoices, receipts and notes).
- Source: general accounting practice and Companies (Accounts) Rules 2014 (reading at summary level). Date 2026-12-23. Confidence C: configuration-level rules, nothing posted by documents changes. Nothing waits on sign-off.

## Financial year closing and carry-forward (PLT-04)

- Answer: in India the financial year of a business runs 1 April to 31 March (Income-tax Act 1961 s.2(9) "previous year"; Companies Act 2013 s.2(41)); books are closed at its end, balance-sheet balances carry forward and income and expense accounts start the new year at nil, with the profit moving to reserves. Decided: a year can be closed only after its last day and only with the next year started (so the balances and number series have somewhere to go); closing records a snapshot of the ledger balances, the year's income, expense and net profit and the stock quantity and value on the last day, locks the year's dates (period lock) and marks it CLOSED; reopening needs a reason and its own permission; the next year's dates follow the earlier one (a year long). The books stay one continuous ledger, so no closing entries are posted yet and reports for a year use voucher dates.
- Source: Income-tax Act 1961 s.2(9) and Companies Act 2013 s.2(41) (general reading, not re-read for this change). Date 2026-12-23. Confidence C for the mechanism; nothing posted changes. Nothing waits on sign-off.

## Destruction of expired and damaged drugs (CMP-14)

- Answer: in India, expired, spurious or substandard drug stock held by a retailer or wholesaler is not sold; it is kept apart and destroyed, and the licensee records it (Drugs and Cosmetics Rules 1945, the licence conditions on keeping records; the state drug control departments commonly ask for the batch, quantity, date, method and a witness, and a drugs inspector for larger lots, with a destruction certificate from an authorised agency where one is used). Decided: the record carries the batches and quantities, date, reason, method (a configurable list), place, optional agency and notes, and 2 to 6 named witnesses (minimum is configuration, default 2); it is linked to an approved write-off (stock adjustment with the DAMAGE or EXPIRED reason) so the books and the register agree, and quantities cannot exceed what the write-off took out; a mistaken record is cancelled with a reason, never edited. Recording moves no stock.
- Source: Drugs and Cosmetics Rules 1945 (record-keeping conditions of Forms 20 / 21 licences) and state drug control practice, general reading, not re-read for this change. Date 2026-12-23. Confidence C (the exact witness and intimation rule differs by state), so the witness minimum, reasons and methods are configuration and nothing posted changes. Nothing waits on sign-off.

## Patient prescription history, consent and minimum data (CMP-08)

- Answer: the history of a patient's prescriptions is personal health data, so under the Digital Personal Data Protection Act 2023 it may be used only on the patient's consent (s.6) and for the stated purpose, limited to what that purpose needs (s.4, s.8 data minimisation), and consent can be withdrawn (s.6(4)). Decided: the history opens only while the customer's consent to keep health details is on record (the same consent as the patient profile, PTY-30; withdrawing it erases the profile and closes the history); a purpose from the closed access list is required each time and each prescription shown is logged; only number, date, schedule, prescriber, bill number and medicine names with quantities are shown (no patient name or address, batches, manufacturers or scans); only the viewer's own branches.
- Source: Digital Personal Data Protection Act 2023 ss.4, 6, 8 (general reading, not re-read for this change); builds on R-63. Date 2026-12-23. Confidence C for the exact wording of the notice (a lawyer to confirm); the gate itself is conservative. Nothing waits on sign-off.

## Selling to a retailer whose drug licence has expired (PTY-04)

- Answer: a wholesale supply is made against a cash or credit memo that records the buyer's name, address and sale licence number (Drugs and Cosmetics Rules 1945, rule 65(5), as the sources found read it); the sources do not state a separate rule that the sale must be refused when the buyer's licence has ended, and exceptions exist (hospitals, institutions, registered practitioners). Decided: the check is a tenant setting `sales.block_expired_retailer_licence`, OFF by default; when on, a draft or posting for a retailer with no drug licence on file or whose latest drug licence has ended is refused with a message naming the licence end date. Customers (patients) are not checked. The seller's own drug licence number is always printed (rule 65(3), R-19).
- Source: indiankanoon.org/doc/16293633 (Drugs and Cosmetics Rules 1945), CDSCO copy of the Rules, general reading, not re-read for this change. Date 2026-12-23. Confidence C for the blocking rule (so OFF), B for printing the licence numbers. Nothing waits on sign-off.

## Telling a customer when a medicine arrives (CRM-11)

- Answer: a message to a customer that a medicine they asked for is available is a service message about their own request, not marketing; it still needs the customer's mobile number and, for WhatsApp, the customer's agreement to receive WhatsApp messages from the business (WhatsApp Business policy: opt-in, approved templates only), and for SMS in India a DLT-registered template (TRAI). Under the DPDP Act 2023 the number is used only for the purpose it was given for. Decided: WhatsApp is used only when the customer's opt-in is on record and a provider is configured, else SMS when one is configured, else no message and the page tells the counter to call; the message names only the medicine and the branch (no prescription detail); a request is notified once and a failed send is shown, not retried. The medicine is not held for the customer.
- Source: WhatsApp Business messaging policy, TRAI DLT regulations, DPDP Act 2023 (general reading, not re-read for this change). Date 2026-12-23. Confidence C; nothing is sent unless a provider is configured. Nothing waits on sign-off.

## SMS through DLT (NTF-04)

- Answer: in India, commercial SMS must be sent through a registered Principal Entity on the operator's DLT platform (TRAI Telecom Commercial Communications Customer Preference Regulations 2018): the entity has an id, each sender header and each message template is registered and approved with its own id, and a message whose text does not match its template is dropped by the operator. Templates carry variables written {#var#} and fall under categories (transactional, service implicit / explicit, promotional); promotional messages also need the recipient's consent. Decided: a business enters its sender header (3 to 11 capitals, 6 usual) and entity id, registers each approved template with its id, category and exact text, and every message is rendered only from a live registered template (variable count must match, each value one line and at most 30 characters); SMS is off until switched on with a header, entity id and a live template; the number is stored masked; the transport (provider account and key) is deployment configuration. Marunthagam never sends promotional messages in this feature.
- Source: TRAI DLT / TCCCPR 2018 and operator DLT portal guidance (general reading, not re-read for this change). Date 2026-12-23. Confidence B for the formats, C for the exact variable length (operators differ, so it is configuration: `meno.sms.dlt.variable-max`). Nothing waits on sign-off.
- **Provider (30-12-2026):** Fast2SMS takes the DLT header, entity id and template id with the full approved text, which is what a business enters here, so it is the adapter built. Read on [its DLT manual page](https://docs.fast2sms.com/reference/dlt-manual-single.md) and [error list](https://docs.fast2sms.com/reference/error-code-list.md); the shape of an error answer is not documented, so only `return: true` counts as sent. Confidence A for the request, C for the error text. [MSG91](https://api.msg91.com/apidoc/textsms/send-sms-flow.php) wants its own flow id and named variables, so it is not built.

## Bank dashboard: cleared marks (ACX-08)
Marking a book entry as cleared by the bank is ordinary bank-reconciliation practice, not a statutory rule. The day limits (not in the future, not before the entry) and who may mark (owner, accountant) are the builder's choice. Confidence C, decided by the AI, 23-12-2026.

## Second approver for sensitive settings (ADM-19)
No statute asks for it; it is ordinary internal control (separation of duties). Decided by the AI, 23-12-2026, confidence C: five kinds (tax, number series, posting rules, own bank accounts, price lists), each off until the owner switches it on; anyone with `approval.request.decide` (owner, branch manager) other than the person who asked may approve; an approval covers one exact change and works once. Built as: `ApprovalGate.requireSecondPerson`.
## Approval of stock adjustments and credit-limit overrides (PLT-19)

- Answer: segregation of duties (the person who records a stock write-down or relaxes a customer's credit control is not the person who approves it) is the standard internal-control expectation for inventory adjustments and credit exceptions (ICAI Standards on Internal Audit / Companies Act 2013 s.134(5)(e) internal financial controls, general reading); no statute fixes the thresholds. Decided: every stock adjustment already needs a second person (INV-07), so the inbox shows each one and decides it through the same service (same permission, same ledger transaction); a credit-limit override is asked for by one person and granted only by an approval from someone holding the grant permission, for one bill, for a short time (4 hours by default, configuration, never beyond the existing maximum). Nothing is approved by the person who asked unless that kind's rule allows it.
- Source: Companies Act 2013 s.134(5)(e), ICAI internal audit standards (general reading, not re-read for this change). Date 2026-12-23. Confidence C; the values are configuration. Nothing waits on sign-off.

## Final accounts layout (ACX-07)

- Answer: the trading account, profit and loss account and balance sheet are the standard final accounts of an Indian trader (Companies Act 2013 s.129 and Schedule III prescribe the formats for companies; a proprietary or partnership pharmacy is not bound to them). Decided: Marunthagam shows the traditional two-sided trading and profit and loss accounts and balance sheet built from the chart's groups (the group's "affects gross profit" flag, already in the chart of accounts, splits trading from profit and loss), with stock valued at landed cost from the stock movements and a clear note that it is not the Schedule III format; a company's statutory accounts remain the accountant's.
- Source: Companies Act 2013 s.129 / Schedule III and ICAI guidance (general reading, not re-read for this change). Date 2026-12-24. Confidence C; nothing is filed anywhere. Nothing waits on sign-off.

## Customer performance statuses (RPT-02, ANX-03)

- Answer: there is no statutory definition of a growing, declining or dormant customer; this is management reporting. Decided: a customer's sales in the period are compared with the period of the same length just before it; a change of +20% or more is growing, -20% or less declining (configuration `meno.reporting.customer-sales.growth-pct` / `decline-pct`), nothing before is new, nothing now is dormant; walk-in bills belong to no customer and are one figure. Nothing is filed or sent anywhere.
- Source: none needed (internal analytics); thresholds are the builder's. Date 2026-12-24. Confidence C; configuration. Nothing waits on sign-off.

## Salesman, medicine and supplier performance statuses (ANX-03, WHS-09)

- Answer: management reporting with no statutory definition, like "Customer performance statuses" above. Decided: the same rule and the same thresholds (configuration `meno.reporting.customer-sales`) for salesmen, medicines and suppliers, on posted bills or purchase invoices with GST, before returns.
- Source: none needed (internal analytics). Date 2026-12-23. Confidence C; configuration. Nothing waits on sign-off.

## Staff performance figures (ANX-08)

- Answer: staff performance is management reporting, with no statutory rule. Per-employee figures are personal data of staff; Marunthagam shows them only to the owner and branch manager (permission), only counts and amounts of bills (no customer or patient details), and ranks nobody. Bills cancelled are credited to the person who made the bill because the bill does not record who cancelled it; this is stated on the page.
- Source: none needed (internal analytics; DPDP Act 2023 purpose limitation applies to staff data, general reading). Date 2026-12-24. Confidence C. Nothing waits on sign-off.

## Salesman commission basis (WHS-09)

- Answer: sales commission is a contract matter between the business and its salesman, not a statutory rate; the base (sales before GST, after returns) is the common practice because GST collected is not the business's income. Decided: commission = the salesman's own percent (master data, DOC-04) on net sales (bills less returns of the period) before GST; the base can be switched to the value with GST by configuration; commission is on bills and returns, not collections; no percent means none. Commission paid to a salesman is the business's expense and may attract TDS (Income-tax Act s.194H applies to commission to agents, general reading); Marunthagam does not deduct or file anything here.
- Source: Income-tax Act s.194H (general reading, not re-read for this change). Date 2026-12-24. Confidence C; configuration. Nothing waits on sign-off.

## Export control and data classification (SEC-11, RPT-11)

- Answer: no Indian statute prescribes export approvals; the DPDP Act 2023 (s.8) requires reasonable security safeguards for personal data and the health and financial fields of a pharmacy are the sensitive ones. Decided: five classes (public, internal, confidential, restricted-financial, restricted-health); exports whose fields include a restricted class need a second person's approval unless the person may export restricted data themselves (owner) or the business switched it off; every file carries a watermark (who, when, job, class); bulk exports (10,000 rows, or 5 in an hour) tell the owner; restricted data is never emailed on a schedule. Limits (PDF 2,000 rows, 5 MB, 7 days kept) are builder's choices, all configuration.
- Source: Digital Personal Data Protection Act, 2023, s.8(5) (general reading, not re-read for this change). Date 2026-12-24. Confidence C; configuration (approval switch `reporting.export_approval_enabled`). Nothing waits on sign-off.

## External accountant (CA) access (PLT-27)

- Answer: an outside accountant or auditor reading a business's books is ordinary practice; no statute prescribes a format. The business stays responsible for the personal data it lets them see (DPDP Act 2023 s.8), so the access is read-only, time-boxed, scoped to books, GST and reports (no customer, patient or prescription masters) and every view is recorded. Decided: default 90 days, at most 366 days, ended at once on request. All limits are configuration (`meno.identity.accountant-access`).
- Source: Digital Personal Data Protection Act, 2023, s.8 (general reading, not re-read for this change). Date 2026-12-24. Confidence C; configuration. Nothing waits on sign-off.

## WhatsApp per-message rates in India (NTF-08)

- Answer: Meta charges per delivered message by category (marketing, utility, authentication; service messages are free or limited-free) since 1 July 2025, in INR for India. Published figures disagree between sources: ₹0.8631 marketing and ₹0.115 utility and authentication (several provider pages), against ₹1.09 and ₹0.145 (one provider page updated for October 2026); the free-service allowance is also reported differently. Decided: no rate is built in; each business enters the per-message rates its provider charges, effective-dated, and the page's cost is an estimate from them (0 and a notice when none is entered). Billing for India accounts moves to INR by 31 December 2026 (Meta documentation).
- Source: https://developers.facebook.com/documentation/business-messaging/whatsapp/pricing and provider pages (not reconciled). Date 2026-12-24. Confidence C; configuration (rates, cap). Nothing waits on sign-off.

## Passkeys, new-device alerts and step-up for business users (SEC-12, SEC-13)

- Answer: NIST SP 800-63B recommends phishing-resistant authenticators (FIDO2 / WebAuthn) for privileged accounts, and CERT-In's 2022 directions and ISO/IEC 27001:2022 A.8.2 / A.5.17 point the same way; none makes them mandatory for a pharmacy. Decided: passkeys are available to owners and administrators; alerts for a new device or network are ON by default; the passkey step-up for a risky sign-in ships OFF (a business turns it on after its people have registered a passkey) and applies only to people who have one, so nobody is locked out; making a passkey mandatory is not built. "Location" is the IP network (no geo-IP database). Thresholds of the score (90 days stale, more than 3 user managers is many) are configuration.
- Source: NIST SP 800-63B section 5.1.7; W3C WebAuthn Level 2; ISO/IEC 27001:2022 A.5.17, A.8.2. Date 2026-12-24. Confidence C: a design choice, not a rule. Nothing waits on sign-off.

## Insider-fraud rule thresholds (SEC-05)

- Answer: no statute or standard fixes how many cancelled bills, reprints or after-hours bills are suspicious; the usual practice (retail loss-prevention exception reporting, ACFE guidance on transaction-level monitoring) is to flag a person who exceeds their peers or a set limit and have a manager review. Decided: nine rules with starting thresholds (5 voids, 5 reprints, 3 discount approvals, 3 returns without a bill, 2 write-offs, 3 price changes during a shift, 3 after-hours bills outside 8 to 22, 5 FEFO overrides, 500 cash shortfall, each over 7 days); every threshold, look-back and the business hours are the business's to change or switch off. Alerts are leads: an owner confirms or dismisses each with a note. Nothing is blocked, deducted or reported to anyone.
- Source: ACFE, Report to the Nations (general reading of occupational-fraud monitoring practice, not re-read for this change). Date 2026-12-24. Confidence C: builder's choices, configuration. Nothing waits on sign-off.

## Business security policies and key rotation (PLT-35, PLT-36)

- Answer: NIST SP 800-63B (current) asks for length over composition rules, no forced periodic change, and at least 8 characters; it allows a business to add rules. ISO/IEC 27001:2022 A.8.5 and A.8.24 call for strong authentication and for key management over the key's life; CERT-In's 2022 directions and the DPDP Act 2023 s.8 require reasonable security safeguards for personal data. None fixes a rotation period for a pharmacy. Decided: the business chooses its own rules (8 to 128 characters, optional upper / lower / digit / symbol), idle and total session limits (off by default), passkey-only roles with a grace period (off by default), and device binding for counters (off by default); sensitive fields are sealed with envelope encryption and keys are rotated at least yearly (configurable), by re-wrapping the data keys, never re-encrypting the data. PAN of customers and suppliers is sealed; a company's own PAN is masked only because the database ties it to the public GSTIN. Nothing is forced on a business that has not chosen it.
- Source: NIST SP 800-63B section 5.1.1; ISO/IEC 27001:2022 A.8.5, A.8.24; DPDP Act 2023 s.8 (general reading, not re-read for this change). Date 2026-12-24. Confidence C: design choices, configuration. Nothing waits on sign-off.

## Data residency, tenant exit and records kept by law (PLT-37)

- Answer: retention periods used as configuration in `retention_rule` (a maintainer edits a row, never code): GST records 6 years (CGST Act 2017 s.36: 72 months from the due date of the annual return); books of account 8 years (Companies Act 2013 s.128; the Income-tax limit is shorter); Schedule H, H1 and X sale and prescription records 3 years (Drugs Rules 1945 r.65). DPDP Act 2023 s.8(7) asks a data fiduciary to erase personal data when its purpose is served unless the law requires keeping it, so those records are kept only for that period and listed on the certificate. India does not require all business data to be stored in India (RBI payment data and some government data are the exceptions), so residency is shown as a declared fact that the operator configures, never claimed as a guarantee. The 30-day cooling-off period before erasure is the builder's choice (configurable).
- Source: indiacode.nic.in (CGST Act s.36), mca.gov.in (Companies Act s.128), cdsco.gov.in (Drugs Rules r.65), DPDP Act 2023 s.8; general reading, not re-read line by line. Date 2026-12-25. Confidence B for the periods, C for the cooling-off and for what counts as "kept" per record type. Nothing waits on sign-off.

## Head-office control for chains (PLT-29)

- Answer: no statute governs how a chain pushes its masters. Decided: nothing is overridable by an outlet until the business ticks it (the default is central control), a push is refused when nothing changed, and every push and override is audited. GST rules are not relaxed: an outlet override never changes an item's HSN or GST rate (those fields are not in the override catalogue), because the rate is set by notification and must be the same in every outlet of one GSTIN.
- Source: design decision; CGST Act 2017 s.15 and the rate notifications (the rate follows the supply, not the outlet). Date 2026-12-25. Confidence C (design choice, configuration). Nothing waits on sign-off.

## Custom fields on items, parties and documents (PLT-30)

- Answer: no statute prescribes extra fields. Decided: values on a posted document are fixed with it (AGENTS.md rule 6, GST invoices are immutable once issued), so only drafts accept values; a custom field never replaces a mandatory GST invoice field (the GST invoice content is fixed by CGST Rules r.46 and is not configurable here); a printable field prints in addition to them. Fields are switched off, never deleted, so history keeps its meaning.
- Source: design decision; CGST Rules 2017 r.46 (invoice particulars). Date 2026-12-25. Confidence C (design choice, configuration). Nothing waits on sign-off.

## Clone set-up and number series (PLT-31)

- Answer: CGST Rules 2017 r.46 requires a tax invoice to carry a consecutive serial number, unique for a financial year; so a cloned series never reuses the source prefix, always starts at 1 and is left out (and named) when no unused prefix fits, instead of risking a duplicate invoice number. A new branch with its own series is allowed (the rule is unique per financial year per registered person, not per branch).
- Source: CGST Rules 2017 r.46(b), indiacode.nic.in; general reading. Date 2026-12-25. Confidence B. Nothing waits on sign-off.

## Break-glass review reminder (SEC-06)

- Answer: ISO/IEC 27001:2022 A.8.2 (privileged access rights) and A.8.15 (logging) expect emergency-account use to be reviewed. No statute fixes a period; the 24-hour default and the repeat interval are the builder's choice, configurable and switchable off (0) on the Privileged access page.
- Source: ISO/IEC 27001:2022 Annex A 8.2, 8.15; general reading. Date 2026-12-25. Confidence C (design choice, configuration). Nothing waits on sign-off.

## Reliability, recovery targets and ransomware-resistant backups (PLT-41, PLT-43, SEC-15)

- Answer: no Indian statute fixes an RPO, RTO or backup design for a pharmacy ERP; CERT-In's April 2022 directions require logs kept 180 days and incident reporting in 6 hours, and the DPDP Act 2023 s.8(5) requires reasonable safeguards against data breach. The targets used are the product's own tiers (ENTERPRISE_READINESS.md section 1). For ransomware resistance the checks follow the common guidance (CISA #StopRansomware: offline or immutable, encrypted copies with separate credentials, tested restores) and ISO/IEC 27001:2022 A.8.13 (information backup): a copy must be encrypted, locked (immutable) for at least 7 more days, protected from deletion and written with credentials that cannot reach the live system; a restore drill is due every 31 days. These numbers are settings, not code.
- Source: CERT-In directions 28-04-2022; DPDP Act 2023 s.8; CISA #StopRansomware Guide; ISO/IEC 27001:2022 A.8.13; general reading. Date 2026-12-25. Confidence C (design choices, configuration). Nothing waits on sign-off.

## TDS on commission (RPT-21), checked 23-12-2026
- Secondary sources (CAclubindia, TaxGuru, India Briefing) and the Income Tax Department's section 393 page: commission or brokerage other than insurance was section 194H and is section 393(1) from 1 April 2026; 2% with a ₹20,000 yearly threshold. Who must deduct differs between sources. Confidence **B** for rate and threshold, **C** for who deducts.
- Built as settings. TDS is **off** (rate 0) until the business sets it. It does not apply to salaried salesmen (that is salary TDS).
- https://www.incometaxindia.gov.in/w/section-393-6 · https://www.caclubindia.com/articles/tds-on-commission-for-fy-202627-56052.asp

### R-72 WhatsApp set-up reminders to business owners: opt-in (PLT-28) — confidence C
- Answer: WhatsApp's business rules ask for the person's opt-in before a business sends them template messages. Marunthagam's sign-up does not ask for it, so WhatsApp reminders from the onboarding pipeline ship OFF (`meno.platform.onboarding.whatsapp-enabled`); email reminders about the owner's own account set-up are on.
- Source: [Meta, template categorization](https://developers.facebook.com/documentation/business-messaging/whatsapp/templates/template-categorization), [RapidXAI guide](https://rapidxai.com/guides/whatsapp-message-templates-and-opt-in/), [Ozonetel guide](https://ozonetel.com/whatsapp-for-marketing/); read as search summaries, not the full pages. Date 2026-12-23. Confidence C. Researched, decided by the AI.
- Also decided (builder's choices, configuration): stuck after 7 days without a move, one message per business in 24 hours, funnel periods of 30 / 90 / 365 days, the funnel ends at 100 posted bills.

### R-38 build note (License page, BE #1624) — confidence C
- No outside source can decide Marunthagam's own sales terms, so R-38 is built as configuration and ships OFF: restricted mode, renewal and pro-rata credit. Grace days are per plan; reminder days are configuration. Researched, decided by the AI, 23-12-2026.
## Agent commission basis (PTY-28)

- Answer: an agent's or salesman's commission is a contract matter, not a statutory rate, so it follows "Salesman commission basis (WHS-09)" above: net sales before GST (configuration), on bills and returns. Decided: a customer may have their own commission % for their salesman and for their agent, which counts over the master's; agents apply to customers (sales), not suppliers. TDS on a posted voucher stays the RPT-21 setting; PAN is stored for it and deducts nothing by itself.
- Source: none beyond WHS-09 (builder's choice, not re-read). Date 2026-12-23. Confidence C; configuration (every percent is master data, none set by default). Nothing waits on sign-off.

### R-73 Repacking medicines (IJX-02) — confidence B
- Repacking drugs for sale needs a licence in Form 25-B from the state licensing authority (Drugs Rules, 1945, Rules 69-A to 74-A), under supervision of an approved person. Marunthagam records the journal and tells the user this; it does not check the licence.
- Sources: https://cdsco.gov.in/opencms/resources/UploadCDSCOWeb/2022/drug_rules/Drugs%20Rules,%201945.pdf , https://drugs.delhi.gov.in/sites/default/files/inline-files/3_forms_and_fees.pdf (read as search summaries, 23-12-2026).

## Tally XML import and Zoho Books API (ACC-10, INT-03, INT-15), researched 2026-12-23
- Tally: ENVELOPE / Import Data, `All Masters` and `Vouchers`, `ALLLEDGERENTRIES.LIST` with `ISDEEMEDPOSITIVE` Yes and a negative amount for a debit, `REMOTEID` against duplicates. https://help.tallysolutions.com/?p=149474 . Confidence B (not yet imported into a real Tally).
- Zoho Books v3 journals: `line_items[].account_id / amount / debit_or_credit`. https://www.zoho.com/books/api/v3/journals . Confidence B. India endpoints (accounts.zoho.in, zohoapis.in) are configuration, confidence C: the sync ships OFF per business.

## WhatsApp Business Cloud API (NTF-03, ENG-01), 2026-12-23
- `POST graph.facebook.com/{version}/{phone-number-id}/messages` with a template; status webhooks signed `X-Hub-Signature-256`; verification with `hub.verify_token` / `hub.challenge`. https://developers.facebook.com/docs/whatsapp/cloud-api . Confidence B (from established knowledge, not tried against a live account). Version and country code are configuration; each business's connection is OFF until switched on.

## Counter billing (`/sales/pos`), researched 23-12-2026, decided by the AI

### R-74 Giving a lower-price medicine instead of the prescribed one (POS-23) — confidence C
- Rule 65(11) and 65(11A) of the Drugs Rules restrict giving a different preparation from the one prescribed; the sources read do not agree on how far that reaches when the salt, strength and form are the same.
- Built as a setting, **OFF**: `pricing.convert_prescription_items`. While it is off, the counter offers lower-price equivalents only for medicines that need no prescription. The item master has no "generic" flag, so the offer is "same salts, cheaper", never "generic".
- Sources: https://future.indiankanoon.org/doc/190749773/ - https://cliniexperts.com/fourth-amendment-in-drugs-cosmetics-rules-2013/

### R-75 Who confirms a patient safety warning at the counter (CMP-13) — confidence B
- The Pharmacy Practice Regulations 2015 make the registered pharmacist review the patient record and prescription before dispensing, including allergies, duplication and interactions (secondary sources; the Council's own PDF https://www.pci.nic.in/pdf/38.pdf was found but not read).
- Built as the setting `compliance.safety_warnings`: `PHARMACIST` (default), `BILLER` or `OFF`. The confirmation is stored with the bill and names the kind and the medicines, never what the customer is allergic to. The allergy families are a starting list for a pharmacist to review.
- Sources: https://www.slideshare.net/slideshow/pharmacy-practice-regulations-2015-69441376/69441376 - https://lawbhoomi.com/what-are-the-legal-duties-and-responsibilities-of-pharmacists/

### R-76 Place of supply of a counter sale to an out-of-state customer (GST-01) — confidence C
- IGST Act s.10(1)(ca), read with circular 209/03/2024, takes the recorded address of an unregistered buyer as the place of supply, and else the supplier's location. Whether it reaches goods handed over at the counter is contested.
- Built as the setting `billing.counter_place_of_supply`, default `BRANCH` (CGST + SGST); `CUSTOMER_STATE` bills IGST on a saved out-of-state customer. The place used is stored on the bill.
- Sources: https://taxinformation.cbic.gov.in/content/html/tax_repository/gst/acts/2017_IGST_Act/active/chapterv/section10_v1.00.html - https://gstcouncil.gov.in/sites/default/files/2024-09/circular-no-209-03-2024.pdf - https://www.barandbench.com/amp/story/law-firms/view-point/place-of-supply-clarification-clarificatory-or-misleading

Services at the counter (POS-26) follow R-34: Marunthagam seeds no service and no rate; the owner enters the SAC, the price and the GST rate or "exempt".

## GST return preparation (GST-03, GST-04, GST-05), 2026-12-23
- B2C large = inter-state invoice to an unregistered buyer above ₹1,00,000 (CBIC Notification 12/2024-Central Tax, from 1 Aug 2024). Source: https://www.gstcouncil.gov.in/sites/default/files/2024-09/central-tax-12-2024-11072024.pdf (search summary; PDF not opened). Confidence B; configuration `meno.gst.b2cl-threshold`.
- Credit use order: IGST credit first, then CGST against CGST/IGST, SGST against SGST/IGST (CGST Act s.49, 49A, Rule 88A). CBIC Circular 98/17/2019-GST: https://gstcouncil.gov.in/sites/default/files/2024-06/circular-98-17-2019-gst.pdf (search summaries; PDF not opened). Confidence B.
- GSTR-1 JSON follows the offline tool's field names; GSTR-2B JSON `data.docdata.b2b`. Confidence B: not yet loaded into the GST offline tool. Check there before uploading. UQC is sent as OTH.

## GST reverse charge, IMS and Schedule X, 2026-12-23 (search summaries; primary texts not opened)
- Self-invoice for reverse charge within 30 days of receipt (Rule 47A): https://taxinformation.cbic.gov.in/content/html/tax_repository/gst/rules/cgst_rules/active/chapter6/rule47a_v1.00.html . Confidence B. Marunthagam does not enforce the 30 days and does not decide which supplies are reverse charge: the user does.
- IMS: an invoice with no action counts as accepted when GSTR-2B is generated; pending stays out; rejected earns no credit: https://tickmarks.in/ims-gst-portal-guide.html . Confidence B.
- Schedule X: prescription in duplicate, one copy kept two years; register of receipts and supplies (Drugs and Cosmetics Rules r.65): https://pharmacycouncil.telangana.gov.in/pdf/Regulations/Guidelines.pdf . Confidence B; state formats not confirmed.

## Sales targets and incentive slabs (WHS-22), 2026-12-23
- Answer: how an incentive slab pays is the business's own policy, not a statutory rule, and published plans differ: some pay one rate, set by the band reached, on all sales; others pay each rate only on the sales inside its band. Decided: chosen on each target (percent of all sales, percent per slab, or a fixed amount for the highest slab reached). No slab, percent or amount is built in; a target pays nothing until slabs are entered. The base is posted wholesale sales less returns, before GST, as for commission (WHS-09). Marunthagam shows the figure only: it posts no voucher and deducts no tax.
- Sources (search summaries, pages not opened): https://pt.slideshare.net/CelineGeorge1/sales-incentives-an-odoo-v12-app (per band) - https://www.scribd.com/document/387292444/incentive (one rate by band reached). Confidence C; configuration, off by default. Nothing waits on sign-off.

## Payment link connection and controlled stock (ADM-01, CMP-10), 2026-12-23
- Razorpay APIs use HTTP Basic auth with key id and secret: https://razorpay.com/docs/api/authentication.md . Testing with `GET /v1/payment_links` is an inference, not yet tried against a real account. Confidence B.
- Which schedules are "controlled" is not confirmed: default H1 and X, configuration `meno.compliance.controlled.schedules`. Confidence C.

## Offers and coupons (CRM-05, PRC-15), 2026-12-23 (search summaries; primary texts not opened)
- GST: a discount shown on the invoice reduces the taxable value (CGST Act s.15(3)(a), see R-05). "Buy one, get one free" is two supplies for one price, not a free supply, and input credit stays available (CBIC Circular 92/11/2019-GST, 7 March 2019). So Marunthagam bills every pack and takes the free one off as a discount. Confidence B. Sources: https://gstcouncil.gov.in/sites/default/files/2024-06/circular-cgst-92.pdf - https://www.pwc.in/assets/pdfs/services/tax/indirect_news_alert/2019/pwc_news_flash_8_march_2019_cbic_clarifies_treatment_of_sales_promotion_schemes.pdf
- Advertising discounts on medicines: some state pharmacy councils and FDAs act against shops with discount boards, citing the Pharmacy Practice Regulations 2015. Whether giving a discount is itself barred is not confirmed. Confidence C: prescription medicines get no offer unless the tenant setting `pricing.offers_on_prescription_items` is turned on (default off), and the page carries a caution. Sources: https://goaspc.org/wp-content/uploads/2025/02/Public-Notice-GSPC-10Feb2025.pdf - https://telanganatoday.com/medical-shops-in-hyderabad-flout-drug-discount-rules - https://thehealthmaster.com/2024/03/05/no-more-discount-banners-for-pharmacies-in-maharashtra/

## Feedback link with a bill (ENG-02)

- Answer: a WhatsApp message needs the customer's opt-in and an approved template (WhatsApp Business Messaging Policy); the DPDP Act 2023 asks that personal data be used only for the purpose consented to and kept no longer than needed. Decided: the link goes only with a bill message, to a customer with WhatsApp consent, is off until the business switches it on with its own approved template (a request for feedback may be classed as marketing by Meta: the business chooses the category when it gets the template approved), the page shows only shop name, bill number and date, asks the customer to leave out health details, and only the hash of the token is kept.
- Source: WhatsApp Business Messaging Policy (business.whatsapp.com/policy); DPDP Act 2023 ss.5-8; general reading. Date 2026-12-23. Confidence C (design choice; ships off).

## Dose reminders to patients (NTF-06)

- Answer: what a person takes and when is health information; the DPDP Act 2023 s.6 asks for consent that is free, specific, informed and unambiguous, for a stated purpose, withdrawable as easily as given (s.6(4)) and followed by erasure when the purpose ends (s.8(7)); s.9 asks for verifiable consent of a parent for a person under 18; DPDP Rules 2025 phase these duties in. WhatsApp's Business policy also needs opt-in and an approved template. Decided: a separate, recorded consent per reminder naming who gave it (patient or guardian), withdrawal stops messages at once and erases the medicine name, the name is sealed and left out of messages unless the business switches that on, a time more than 30 minutes past is not sent, and the whole feature ships off.
- Source: Digital Personal Data Protection Act 2023 ss.6, 8, 9 (meity.gov.in); DPDP Rules 2025; WhatsApp Business Messaging Policy; general reading, not re-read line by line. Date 2026-12-23. Confidence C (ships off behind a business setting).

## Customer and product flags (ANX-04, ANX-10)

- Answer: there is no statutory or agreed rule for "may be leaving", "buying less" or "due for a refill". Decided by the AI: compare each customer with their own habit (the middle gap between bill days, at least three days billed); away longer than 200% of it is a risk; 20% down on the 90 days before is declining. All are settings. A refill date is only an expectation, so the page says to ask first and sends nothing.
- Medicines a person buys are health information: shown only with the permissions of the customer history page, with no download.
- Source: design choice, no source. Date 2026-12-23. Confidence C (information only; nothing is blocked, billed or sent because of it).

## Tamil and Hindi screens (PLT-18)

- Answer: no rule found that a pharmacy's software must be in a state language; English is used by default. Decided by the AI: legal papers stay in English, screens follow the person's choice. The translations were written by an AI and need a native speaker's reading, above all the billing words.
- Source: design choice, no source opened. Date 2026-12-23. Confidence C (off until a person or the business chooses the language).

## AI assistant: provider, notice and what is sent (R-52, AIA-03, AIA-08, AIA-10)

- Answer: Groq's chat completions API is OpenAI-compatible with tool calling (`https://api.groq.com/openai/v1/chat/completions`); its terms on retention, training use and region change and must be read by the operator before a key is set. DPDP Act 2023: consent after a notice (ss.5-6), purpose limitation, erasure when no longer needed (s.8(7)), reasonable safeguards (s.8(5)); processing by a provider outside India is allowed unless the government restricts that country (s.16). Decided: off by default; the owner accepts a versioned notice (a new version switches it off until accepted again); personal identifiers and patient and doctor names removed before anything is stored or sent; 90-day retention of redacted text; default 50 questions a person a day and 10 a minute per business; plan features `assistant-plus` / `assistant-pro` raise the daily number. The provider, model and key are the operator's configuration: none is chosen in code.
- Source: console.groq.com/docs (API compatibility, tool use); DPDP Act 2023 (meity.gov.in); general reading, the provider's current terms were not re-read for this change. Date 2026-12-24. Confidence C (ships off).

## AI assistant: embedding provider and store documents (R-52, AIA-12)

- Question: which embedding provider may receive a business's document text, and on what terms? Answer: the OpenAI-compatible `/v1/embeddings` shape is supported; no provider is chosen in code. As one reference, OpenAI's "Your data" guide says API data is not used for training unless the customer opts in and abuse-monitoring logs are kept up to 30 days (zero retention needs approval); the operator must read the chosen provider's current terms. Decided: document search is off until the owner turns it on; text is redacted before storing or sending; the file is not kept; removal deletes the text; without a provider the search is by words.
- Source: https://developers.openai.com/api/docs/guides/your-data (read through a web search summary, not the page itself). Date 2026-12-23. Confidence B for the quoted terms; the choice of provider is unconfirmed, so it ships off.

### R-77 GSP / IRP and e-way bill response fields — confidence B (searched 23-12-2026)
- e-Invoice (IRN) response: `Irn` (64 characters), `AckNo`, `AckDt` (`yyyy-MM-dd HH:mm:ss`), `SignedQRCode`. Sources (provider documentation of the government-compatible API; NIC's own sandbox page was not read): https://docs.cleartax.in/cleartax-docs/e-invoicing-api/e-invoicing-api-reference/govt-compatible-apis/generate-irn · https://docs.logitax.in/Docs/Generate_IRN
- e-Way bill response: `ewayBillNo`, `ewayBillDate`, `validUpto` (`dd/MM/yyyy hh:mm:ss a`); the invoice-portal form is `EwbNo`, `EwbDt`, `EwbValidTill`. Sources: https://docs.mastersindia.co/eway/generate-e-way-bill · https://docs.atlas.vayana.com/reference/generateewaybill
- Built as: the `GSP` e-invoice provider and the e-way address of the business's own connection (`/admin/integrations`). Nothing is sent until the business enters its account and chooses the provider. A provider that wraps the answer differently from `data` / `result`, or signs in by a token exchange instead of a fixed header key, needs its own adapter. Not tried against a real GSP.
- **Cancelling an IRN (30-12-2026, B):** within 24 hours, `Irn` + `CnlRsn` (1 duplicate, 2 data entry mistake, 3 order cancelled, 4 others) + `CnlRem` (up to 100); not while an e-way bill is live; the same invoice number can't be registered again. Sources: https://einv-apisandbox.nic.in (Cancel IRN) · https://docs.cleartax.in/e-invoicing-v2/faqs · https://tallysolutions.com/gst/how-to-cancel-e-invoice-in-gst/. Built as `meno.gsp.cancel-window`.
- **E-way bill numbers become 14 digits (A):** https://einv-apisandbox.nic.in/release-notes.html, note of 23-11-2026 (sandbox; no production date given). Both 12 and 14 digits are accepted.
- **Headers (A for ClearTax):** its government-compatible API wants the token, `x-cleartax-product` and `gstin`, and answers a refusal as `Success "N"` with `ErrorDetails`: https://docs.cleartax.in/cleartax-docs/e-invoicing-api/e-invoicing-api-reference/govt-compatible-apis/generate-irn. So the connection carries extra headers.
- The same release notes make e-invoices for reverse-charge supplies voluntary from 15-12-2026 and mandatory from 01-01-2027, made by the recipient. **Not built ⚠.** A pharmacy above the limit that buys under reverse charge uses the portal for those.
- ABDM (R-32): Marunthagam accepts FHIR R4 bundles from the business's ABDM integrator; it does not call ABDM and is not certified.

### R-78 GST rates of pharmacy HSN codes — confidence B (searched 24-12-2026)
- Source (primary, official): PIB press release "Recommendations of the 56th Meeting of the GST Council" (03-09-2025), annexure, https://gstcouncil.gov.in/sites/default/files/2025-09/press_release_press_information_bureau_0.pdf. Goods rates apply from 22-09-2025. The legal instrument (Notification 9/2025-CT(Rate)) was **not** read: cbic-gst.gov.in refused the automated request.
- Drugs and medicines and the medical goods listed in `V202612312000`: 5% (33 named life-saving drugs from 12% and 3 from 5% go to nil).
- The 57th meeting release (08-10-2026) shows no change to these headings in a text search. Notifications of 27-10-2026 (02/2026 to 10/2026, from 01-11-2026) were not read ⚠.
- **Not listed: sanitary pads (9619, exempt status not confirmed) ⚠.**
- Decision (AI): ship as suggestions. Nothing is saved until a person with `taxation.settings.manage` presses Fetch GST, which saves the general rate (owner's choice, 24-12-2026).
- Third-party rate APIs rejected: gstaccelerator.in returned 5% for split air conditioners (taxed at 18%); hsn.krakelabsindia.com still returns 12% for HSN 3004.

### R-79 Razorpay at the counter (POS-08) — confidence B (read 30-12-2026; not tried against a real account)
- UPI Payment Links are refused with test keys; a standard link can be limited to UPI with `options.checkout.method`; `expire_by` at least 15 minutes ahead; test mode allows 30 links per business; only a `created` link can be cancelled. QR Codes (`upi_qr`) must be enabled by Razorpay per account. In test mode `success@razorpay` pays.
- UPI apps can scan only QR Codes made in live mode (https://razorpay.com/docs/payments/qr-codes/faqs.md). A `upi_qr` ends within 2 hours (`close_by`); the error for an account without the feature is not documented, so any 4xx falls back to the link.
- Decision (AI): live keys use a `upi_qr`; test keys, or an account without QR Codes, use a standard link limited to UPI. Both open when a UPI bill is saved.
- Sources: https://razorpay.com/docs/api/payments/payment-links/create-standard.md - https://razorpay.com/docs/api/payments/payment-links/create-upi.md - https://razorpay.com/docs/api/payments/payment-links/customise-payment-methods.md - https://razorpay.com/docs/api/payments/payment-links/cancel-standard.md - https://razorpay.com/docs/api/qr-codes/create.md - https://razorpay.com/docs/payments/payments/test-upi-details.md

### R-80 MRP revision and old stock (INV-19) — confidence B for a lower price, C for raising one (searched 30-12-2026; read through search summaries, not the primary texts)
- Lower price: an NPPA office memorandum of 13-04-2016 is reported to say that stock already in the market at a higher price must be sold at the revised price, and that companies may send the revised price list to dealers and retailers by email or WhatsApp. Relabelling is reported as not compulsory when the price is complied with. Sources: https://www.psalegal.com/nppa-clarifies-implementation-of-prices-fixed-under-dpco-2013/ - https://medicaldialogues.in/news/industry/pharma/re-labelling-for-price-revision-not-mandatory-if-drug-makers-ensure-price-compliance-nppa-105010
- New label: Legal Metrology (Packaged Commodities) Rules 2011, rule 18: a sticker may show a lower MRP but must not cover the printed one. Source: https://consumeraffairs.nic.in/organisation-and-units/division/legal-metrology/updated-package-commodity-rule (the wording of rule 18 was not read) ⚠.
- Higher price on packs already printed: no source found that allows a retailer to do it. Confidence C.
- Decision (AI): from the chosen day the new MRP applies to every matching batch in every branch, old stock included; posted bills keep their price; the screen lists the packs to relabel and says to keep the printed MRP readable. Raising an MRP is refused unless the setting `stock.mrp_increase_allowed` is on (default off), and then only for one named batch.
