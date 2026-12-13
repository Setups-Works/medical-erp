# Desk check of P2 compliance rules (2026-12-13)

Done on Nitheesh's instruction using public web sources. **This is not expert sign-off.** Only rules whose official text matched our docs lost their ⚠. Everything else stays open with the findings below.

| Rule | Finding | Result |
|---|---|---|
| CERT-In directions (#915) | 6-hour incident report and 180-day in-India log retention confirmed by PIB release PRID 1820904 and law-firm notes; directions dated 28-04-2022, in force 27-06-2022. | ⚠ removed |
| Schedule H1 register (#429) | **Read from the official CDSCO consolidated Drugs Rules PDF (2026-12-13).** Rule 65(3)(h): the supply of a Schedule H1 drug is recorded in a separate register at the time of supply, giving the name and address of the prescriber, the name of the patient, the name of the drug and the quantity supplied, and the records are maintained for **three years** and open for inspection. Our doc (three years) is right. The earlier 'two years' excerpt was Rule 65(7) (general registers, at least two years unless a rule says otherwise) and Rule 65(9) (Schedule X prescription copy and signed orders to hospitals, two years). | ⚠ removed for H1 |
| Other Rule 65 points read from the same text | Schedule H and H1 retail only against a registered medical practitioner's prescription (65(9)(a)); a Schedule H or H1 prescription is not dispensed more than once unless the prescriber says so, and no substitution (65(11), 65(11A)); Schedule X prescriptions in duplicate, one copy kept two years (65(9)(a)); Schedule X stored under lock and key (65(12)); carbon copies of wholesale cash or credit memos kept three years (65(5)). The Schedule X register wording and pharmacist-on-bill rules were not located in the span read. | Schedule H and X rows keep ⚠ for the parts not read |
| Schedule X (#430) | **Read from the official CDSCO Drugs Rules PDF (2026-12-13), Rule 65(9)(a), 65(12), 65(21).** Matches our row; the register particulars are now recorded in COMPLIANCE.md. NDPS (#431) is a separate Act and was not read. | ⚠ removed for Schedule X |
| Pharmacist (#432) | **Rule 65(1), 65(2), 65(3), explanation.** Supervision by a registered pharmacist is confirmed; the registration number on the bill is not a Rule 65 requirement. | ⚠ removed |
| Rule 65(17) expired drugs (feeds #811) | No drug is sold or stocked after its expiry of potency, except stock for which steps have been taken with the manufacturer for withdrawal, reimbursement or disposal, which must be stored separately in packages marked "Not for sale". The records, witnesses and method of destruction are not in this rule. | ⚠ stays for destruction records |
| Cash memo and pharmacist (#427, #432) | Rule 65: retail supply against a cash or credit memo with dealer name, address, licence number, serial number and the registered pharmacist's signature. | ⚠ stays: confirm with pharmacist |
| NPPA / DPCO (#805) | **Corrected 2026-12-13 from the official text** (Department of Pharmaceuticals office memorandum on DPCO 2013 para 24, read from pharma-dept.gov.in, file dated 2017). The manufacturer, not the retailer, must issue the revised price list or supplementary list (Form V) to dealers, retailers, State Drug Controllers and the Government. Selling a scheduled formulation above the ceiling price plus applicable local taxes is overcharging, and the manufacturer is liable to deposit the overcharged amount with interest (paras 14(2) and 16). If the manufacturer can show it communicated the revised price list, the overcharge counted against a retailer or distributor is limited to the stock of that batch the retailer handled. The earlier note here that the retailer must display the price list under para 24(4) came from a secondary source and is **not supported** by this text. Not read: the DPCO 2013 text itself and the current NPPA ceiling-price order. | ⚠ stays: confirm warn vs block with a pharmacist; MENO should compare batch MRP and sale price with the ceiling plus tax, and not assume a display duty |
| DPDP (#812, #868, #884, #885) | DPDP Rules 2025 notified 2025-11-13; most duties start in stages (about 18 months). Breach: immediate intimation, detailed report within 72 hours. `SECURITY.md` says plain 72 h; update after counsel review. | ⚠ stays |
| TDS on commission (#905), TDS on goods (#807) | s.194H: 2%, threshold Rs 20,000 from 1-4-2025, 20% without PAN. s.194Q: 0.1% on purchases above Rs 50 lakh. One source says the sections renumber under the new Income Tax Act from FY 2026-27 (s.393). | ⚠ stays: CA to confirm section numbers |
| MSME payments (#806) | No result for the 45-day rule or s.43B(h). | ⚠ stays |
| Dosage label wording (#843), State rules (#440), others | Not searched. | ⚠ stays |

## Second batch (GST and tax)

| Rule | Finding | Result |
|---|---|---|
| E-invoice threshold | Notification 10/2023-Central Tax (10-05-2023, gstcouncil.gov.in/node/4365) lowers the limit to Rs 5 crore from 1-8-2023. Matches R-02. The 30-day IRP reporting rule for Rs 10 crore and above was not re-checked. | Matches; ⚠ stays until the 30-day rule is checked |
| GST rates on medicines (#842) | Press coverage of the 56th Council (effective 22-9-2025): 33 drugs 12% to nil, 3 drugs 5% to nil, all other medicines 12% to 5%. The CBIC notification text was not found. | ⚠ stays: seed `hsn_tax` only from the CBIC notification |
| GST invoice rules (#434) | CBIC Rule 46 page exists (taxinformation.cbic.gov.in, rule46_v1.00) but its text was not retrieved. Commentary: serial, unique per financial year, up to 16 characters; HSN digits are set by a separate notification. | ⚠ stays |
| GST on freight, packing, interest (#832, #808) | s.15(2)(c)(d) commentary: packing and freight charged by the supplier, and interest or late fee for delayed payment, are part of value. One AAR ruling is cited; treat as contested. | ⚠ stays |
| Inter-branch transfers (#810), reverse charge and IMS (#809) | Commentary: different GSTINs of one person are distinct persons, so a transfer is a supply (s.25 and s.15, Rule 28). IMS: deemed accepted if no action; draft GSTR-2B on the 14th. RCM categories not retrieved. | ⚠ stays |
| E-way bill Rs 50,000 (R-03), s.43B(h) MSME | No usable results. | ⚠ stays |

## Attempted official-text reads (2026-12-13)
- Rule 65, Drugs Rules (indiankanoon): host did not resolve; not read. H1 retention (two or three years) is still open.
- Rule 46, CGST Rules (CBIC): TLS certificate error; not read.
- DPCO memorandum (pharma-dept.gov.in): read; see the NPPA row above (it corrected an earlier claim).

## Schedule H (#428), read from the CDSCO Drugs Rules PDF (2026-12-13)
Rule 65(9)(a), 65(11), 65(11A), 65(3) and 65(7) (prescription, no repeat, no substitution, register particulars, two-year minimum) and Rule 97(1)(b) (Schedule H container label: Rx symbol and the red-box caution words). The Schedule H row in COMPLIANCE.md lost its warning. Schedule G, H1, X and NRx label wordings are in Rule 97(1) and were not needed for the Schedule H card.

## Licence forms and duration (#427), read from the CDSCO Drugs Rules PDF (2026-12-13)
Rules 61 (forms), 62 (one licence per place), 63 (duration: retention fee every five years, late fee 2% a month up to six months, then deemed cancelled) and 65(4), 65(5) (licence numbers on retail and wholesale memos). This replaces the earlier assumption of a yearly renewal date; any supplier-licence or retailer-licence validity check in MENO (PTY-04, PUR-02, WHS) should use the five-year retention-fee due date plus the six-month late window. State drug controller specifics (#440) were not read.
