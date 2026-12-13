# GSTIN verification providers for PTY-15 / INT-17 (desk comparison)

Written 2026-12-13 from public web pages for Hub #999. **Desk research only**: no account was opened and no API was called, so returned fields and cancelled-status handling are unverified for every vendor. Decision owner: Nitheesh. Related: [R-31](../../compliance/RESEARCHED_ANSWERS.md), `GstinVerifier` port in `integrations`.

| Provider | Price seen | Notes |
|---|---|---|
| GST Validator ([gstzen.in](https://gstzen.in/gst-validator-api-pricing-details)) | Rs 3,500 per 5,000 calls, Rs 5,000 per 10,000, Rs 8,250 per 25,000 a year, plus tax (about Rs 0.33 to 0.70 per call) | Annual packs; fields not checked |
| Cashfree ([docs](https://www.cashfree.com/docs/secure-id/know-your-business/verify-gstin.md)) | Not seen | Documented endpoint, 100 requests per minute per key; response fields not seen |
| Masters India ([page](https://www.mastersindia.co/gst-number-verification-api-bulk-utility/)) | Not seen | Bulk verification utility; also an e-invoice GSP, which may bundle with INT-01 |
| GSTVerify (getbusiness.co.in) | Rs 99 per call of up to 500 GSTINs; 5 a day free | Bulk oriented |
| Apify scrapers | $0.005 to $0.01 per GSTIN | Scrapers, not official APIs; can return format-derived data. Do not use |
| ClearTax, Karza, Signzy | Not found | Ask for quotes |

## Findings
1. Per-call prices are low (under Rs 1), so cost is not the deciding factor; reliability and data freshness are.
2. Not confirmed for any vendor: legal name, trade name, address, registration type, and a distinct Active / Cancelled / Suspended status (the fields PTY-15 needs).
3. Prefer the provider that is also the e-invoice GSP (INT-01), so one contract and one sandbox cover both.

## To do before choosing (Jeeva)
- Open sandbox accounts with two or three vendors and call each with synthetic and one known cancelled GSTIN; record the fields returned.
- Record rate limits, timeouts, and whether the response is live from the GST portal or cached.
- Check data-processing terms (DPDP: R-23) because GSTINs of proprietors can be personal data.

> Accepted by Nitheesh on 2026-12-13 as the deliverable for this card, as desk research. Vendor quotes, sandbox calls and expert confirmation listed above are still open follow-ups.
