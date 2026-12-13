# Compliance notes (India)

> Owner: Nitheesh confirms each rule with qualified professionals; Prakalya researches and drafts. **This is a research checklist, not legal advice.** Every item must be confirmed with a qualified pharmacist, CA and/or lawyer before it becomes a business rule; record the source and date next to each confirmed item. MENO supports a licensed pharmacy's record-keeping; it does not replace the pharmacist's legal responsibility.

Researched answers with sources for the ⚠ rows: [RESEARCHED_ANSWERS.md](RESEARCHED_ANSWERS.md); every open rule with its status: [RULES_TO_CONFIRM.md](RULES_TO_CONFIRM.md).

| Area | What MENO must support | Status |
|---|---|---|
| Drugs and Cosmetics Act 1940 & Rules 1945 | Retail (Form 20/21) and wholesale (20B/21B) licence numbers on bills; licence expiry tracking | ⚠ VERIFY exact print requirements |
| Schedule H | Rx required; label/warning; record of sale | ⚠ VERIFY |
| Schedule H1 | Separate register at the time of supply: prescriber name and address, patient name, drug name and quantity supplied; records kept **three years** and open to inspection (Drugs Rules 1945, Rule 65(3)(h), inserted by G.S.R. 588(E) of 30-08-2013). Source: CDSCO consolidated Drugs Rules PDF (cdsco.gov.in), read 2026-12-13 on Nitheesh's instruction; researched R-18. Pharmacist review still advised. | Desk-confirmed 2026-12-13 from the official text |
| Schedule X | Retail only on a prescription, in duplicate, one copy kept **two years** (Rule 65(9)(a)); signed written order for supply to doctors and hospitals kept two years (65(9)(b)); stored under lock and key or in a separated part with access only to responsible persons (65(12)); supply recorded at the time of supply in a **bound, serially page-numbered register with a separate page for each drug** (65(21)): date, quantity received with supplier name, address and licence number, drug name, quantity supplied, manufacturer, batch or lot number, patient or purchaser name and address, prescription reference number, bill number and date, signature of the person supervising the supply. Source: CDSCO consolidated Drugs Rules PDF (cdsco.gov.in), read 2026-12-13 on Nitheesh's instruction; researched R-18, R-27. Pharmacist review still advised. | Desk-confirmed 2026-12-13 from the official text |
| NDPS | Narcotic records, state rules | ⚠ VERIFY scope for MVP (likely block sale in MVP) |
| Pharmacist | Retail supply on a doctor's prescription only by or under the personal supervision of a registered pharmacist (Rule 65(2)); compounding under a registered pharmacist (65(1)); the prescription register entry carries the registered pharmacist's signature (65(3)); "Registered Pharmacist" means one registered under section 2(i) of the Pharmacy Act 1948 (explanation to 65). Rule 65 does **not** require the pharmacist's registration number on the bill: printing it is a MENO product choice, and state rules were not checked. Source: CDSCO consolidated Drugs Rules PDF (cdsco.gov.in), read 2026-12-13 on Nitheesh's instruction. | Desk-confirmed 2026-12-13 from the official text (registration number on bill: product choice) |
| Banned FDCs / recalls | CDSCO notifications; block sale | ⚠ source & update process |
| GST invoice rules | Mandatory fields (GSTIN, HSN, place of supply, tax breakup, invoice no. series ≤ 16 chars, unique per FY) | ⚠ VERIFY |
| E-invoice | Mandatory when AATO exceeded ₹5 cr in any FY since 2017-18 (N 10/2023, from 01-08-2023); AATO ≥ ₹10 cr must report to IRP within 30 days (GSTN advisory, from 01-04-2025) — researched R-02 | ⚠ CA to confirm |
| E-way bill | Movement of goods above ₹50,000 (Rule 138), intra-state thresholds per state, annexure items exempt — researched R-03 | ⚠ CA to confirm |
| GST returns | GSTR-1, 3B data exports; composition dealers file differently | ⚠ VERIFY |
| Record retention | Accounts & invoices retained ~6–8 years | ⚠ VERIFY |
| Default chart of accounts | Groups, system ledgers and posting rules in `docs/architecture/CHART_OF_ACCOUNTS.md` (incl. stock write-off entry and free-goods cost) reviewed by a CA | ⚠ VERIFY with CA before P5 |
| DPDP Act 2023 | Notice, consent, purpose limitation, data principal rights, breach notification | ⚠ VERIFY with lawyer |
| State rules | State drug controller specifics | ⚠ per pilot state (Tamil Nadu first) |
| NPPA / DPCO ceiling prices | Source, update frequency and enforcement (warn vs block) of ceiling prices for scheduled formulations (CMP-12, CALCULATIONS §19) | ⚠ VERIFY with pharmacist / CA |
| MSME payments | Payment limit for micro/small suppliers and its income-tax effect (PTY-23) | ⚠ VERIFY with CA |
| TDS / TCS on goods | Sections, thresholds, rates and turnover conditions (e.g. 194Q) for purchases and sales (PTY-22, ACX-06, CALCULATIONS §16) | ⚠ VERIFY with CA |
| Interest on overdue | Whether an interest debit note carries GST and how it is posted (PTY-29) | ⚠ VERIFY with CA |
| Reverse charge and IMS | RCM cases for a pharmacy; current IMS / GSTR-2B process (GST-12, GST-14) | ⚠ VERIFY with CA |
| Inter-branch transfers | Transfers between branches with different GSTINs: tax invoice vs delivery challan (DOCUMENT_FIELDS §7) | ⚠ VERIFY with CA |
| Expired-stock destruction | Records, witnesses and method required for destroying expired / damaged medicines (CMP-14) | ⚠ VERIFY with drug inspector guidance |
| GST rate list for medicines | Current GST rate per HSN after the September 2025 rationalisation (12 % slab reportedly removed; Nil / 5 % / 18 %) before seeding `hsn_tax` (GST-15) | ⚠ VERIFY with CA and CBIC notification |
| Patient-data retention | How long prescriptions and H1 patient details must be kept and when they must be deleted (SEC-17) | ⚠ VERIFY with pharmacist and lawyer |
| CERT-In directions | Report specified incidents to CERT-In within 6 hours of noticing; keep ICT logs for a rolling 180 days within India and give them to CERT-In on request (Directions of 28-04-2022 under IT Act s.70B(6), in force 27-06-2022). Source: PIB release PRID 1820904 and CERT-In directions, desk-checked 2026-12-13 on Nitheesh's instruction (RESEARCHED_ANSWERS R-24); counsel review still advised before enterprise contracts. (PLT-44) | Desk-checked 2026-12-13 |
| TDS on commission | Section, rate and threshold for TDS on salesman / agent commission (RPT-21) | ⚠ VERIFY with CA |
| Doctor incentives | Confirm MENO must not offer per-medicine doctor commissions (medical council ethics, pharma marketing code) | ⚠ VERIFY with lawyer |
| Marketing messages | Consent, opt-out and DLT rules for greetings, offers and "notify when available" messages (CRM-11, CRM-12) | ⚠ VERIFY with lawyer |
| Sign-up consent | DPDP notice and consent text at sign-up and for support access during onboarding (AUT-04, AUT-14) | ⚠ VERIFY with lawyer |
| Dosage label wording | Required and allowed text on dispensing labels (INV-21) | ⚠ VERIFY with pharmacist |
| Combined bill with returns | Netting sales returns and breakage / expiry returns on the same printed document as a tax invoice: returns as separate linked credit notes, replacement as invoice lines (WHS-15) | ⚠ VERIFY with CA |
| GST on charges | GST rate on freight, insurance and packing charged on the invoice (follows the goods, highest rate, or separate supply) (DOC-06) | ⚠ VERIFY with CA |
| Returns without bill | Whether medicines may be taken back without the original bill and at what value (RET-09) | ⚠ VERIFY with pharmacist |
| AI assistant (external LLM) | Sending business data to a third-party AI provider (Groq first, AIA-08): DPDP notice and consent by the owner, how long the provider keeps data and whether it trains on it, no patient data, party names only on opt-in (R-52) | ⚠ VERIFY with lawyer |
| Patient data | Allergy and chronic-condition fields, ABHA no.: consent and access rules under DPDP (PTY-30); walk-in name and mobile stored on bills (POS-30): notice, consent and retention | ⚠ VERIFY with lawyer |

Rules confirmed here are copied into the relevant FRS and referenced by feature ID.
