# Indian medicine data sources for CAT-10 / INT-11 (desk comparison)

Written 2026-12-13 from public web pages for Hub #760. **Desk research only**: no vendor was contacted, no quote was received, and no licence file was read. Each row says what is unverified. Decision owner: Nitheesh. Related: [R-30](../../compliance/RESEARCHED_ANSWERS.md).

| Source | What it offers | Barcode lookup | Update | Cost | Licence | Verdict |
|---|---|---|---|---|---|---|
| GS1 India DataKart | Cloud repository of retail product data linked to the GS1 global registry; API is a Premium feature for GS1 India subscribers ([DataKart Premium](https://gs1india.org/datakart/datakart-premium)) | Yes, by GTIN (EAN-13) | Maintained by brand owners | Not published; ask GS1 India | Subscriber terms, unread | Best fit for barcodes; check how many Indian pharma brands are listed |
| Community datasets (e.g. [Indian Medicine Dataset](https://www.github.com/junioralive/Indian-Medicine-Dataset), about 254,000 rows with price, manufacturer, pack, composition; Kaggle mirrors about 195,000 rows) | Brand, salt composition, manufacturer, price | **No barcode field seen** | Static snapshots | Free | **Not stated in the pages read**; origin of the data unclear (likely scraped) | Do not ship in a product until the licence and origin are confirmed. Fine for local demo data only |
| Commercial scrape vendors (e.g. Actowiz medicine database API) | Composition-level data by API or Excel | Not stated | Not stated | Quote needed | Vendor terms, unread | Ask for sample, licence for resale inside a SaaS, and update frequency |
| CDSCO lists ([Approved New Drugs](https://cdsco.gov.in/opencms/en/Approval_new/Approved-New-Drugs/)) | Approved new drugs by year, as PDF | No | Yearly and monthly lists | Free | Government site terms, unread | Useful as a cross-check of approvals, not as a product catalogue |
| NPPA price lists | Ceiling prices for scheduled formulations | No | Per order | Free | Unread | Needed for CMP-12; no machine-readable download found in this search |

## Findings
1. No free source with both a clear licence and barcode lookup was found.
2. Barcode (EAN-13) lookup realistically means GS1 India DataKart or a licensed commercial database. Both need a sales conversation.
3. Product create must work without any source (manual entry), as CAT-10 already says, so this choice does not block P3.

## To do before choosing (Prakalya or Jeeva)
- Ask GS1 India for DataKart Premium API pricing and the share of Indian pharma GTINs covered.
- Ask one commercial vendor for a sample, licence terms for use inside Marunthagam, and refresh frequency.
- Read the licence file of any community dataset before using it; check NPPA and CDSCO terms of use.
- Run 100 real bill items against the shortlist (Hub #756) for the hit rate.

> Accepted by Nitheesh on 2026-12-13 as the deliverable for this card, as desk research. Vendor quotes, sandbox calls and expert confirmation listed above are still open follow-ups.
