# Desk check of P2 compliance rules (2026-12-13)

Done on Nitheesh's instruction using public web sources. **This is not expert sign-off.** Only rules whose official text matched our docs lost their ⚠. Everything else stays open with the findings below.

| Rule | Finding | Result |
|---|---|---|
| CERT-In directions (#915) | 6-hour incident report and 180-day in-India log retention confirmed by PIB release PRID 1820904 and law-firm notes; directions dated 28-04-2022, in force 27-06-2022. | ⚠ removed |
| Schedule H1 register (#428-430) | Rule 65(3)(h): separate register at time of supply with prescriber name and address, patient name, drug, quantity. One search excerpt of Rule 65(9) said two years; our doc says three years (G.S.R. 588(E), 2013). Not settled. | ⚠ stays: read the current CDSCO consolidated text |
| Schedule X (#431) | Rule 65: supply on prescription, in duplicate; separate register (Rule 65(21)); lock and key. NDPS scope not found. | ⚠ stays |
| Cash memo and pharmacist (#427, #432) | Rule 65: retail supply against a cash or credit memo with dealer name, address, licence number, serial number and the registered pharmacist's signature. | ⚠ stays: confirm with pharmacist |
| NPPA / DPCO (#805) | Retailer must display the price list (DPCO 2013 para 24(4)); overcharge above ceiling plus local tax is recoverable with interest. The 935-formulation and April 2026 revision figures come from secondary sources. | ⚠ stays: check the NPPA notification |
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
