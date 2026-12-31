# Test cases: license console (issue, manage, invoice)

Features: LIC-02, LIC-08, LIC-11. Page: `/platform/licenses`. Format follows [TEMPLATE.md](TEMPLATE.md), one row per case. Written 23-12-2026 by the builder's AI agent from the code; Prakalya has not accepted the story, QA has not reviewed the cases, and nothing here has been run on staging. Synthetic data only.

## User story

As Marunthagam staff, I want to issue a license key to a buyer, manage it through its life and invoice it with GST, so that a business gets exactly the plan it paid for and every change can be traced.

## Acceptance criteria

1. Staff issue a key with the buyer's details, plan, dates, trial flag, limit overrides and notes. The key is shown once, can be printed or emailed, and only its keyed hash and last four characters are stored. A repeated request never creates a second license.
2. Staff list and filter licenses by search, status, plan and expiry, and see each one's history and activations.
3. Staff extend, change plan, suspend, resume, revoke, re-issue the key or transfer. Each needs a reason, is kept in the history, and an activated business's plan follows. A revoked license cannot change.
4. A stale screen cannot overwrite a newer change.
5. Invoices use Marunthagam's billing details, service code and rate as staff entered them. With none entered, nothing is invoiced. The same state is charged CGST and SGST, another state IGST.
6. A raised invoice never changes; a full credit note reverses it, once.
7. Only staff holding the permission can see or act; a business's sign-in never reaches these screens.
8. Every refused value is named beside its field. The page works by keyboard, at 375 px and 1280 px, in light and dark.

## Cases

Result is the automated test only: **Pass** = the named test passed on 23-12-2026, **Not run** = no automated test. `console` = `LicenseConsoleIntegrationTest`, `browser` = `platform-licenses.spec.ts` (on mock data).

| ID | Criterion | Type | Expected | Automated by | Result |
|---|---|---|---|---|---|
| TC-LIC-01 | 1 | Functional | Issue returns the key; repeating the request returns the license without it | `console` | Pass |
| TC-LIC-02 | 1 | Boundary | Limit 0, short phone, bad GSTIN, trial with no end date and a past end date are refused | `console` | Pass |
| TC-LIC-03 | 1 | Functional | A business activates the issued key; history shows issue and activation | `console` | Pass |
| TC-LIC-04 | 1 | Functional | The key is printed, saved as PDF and received by email | none | Not run |
| TC-LIC-05 | 2 | Functional | Each filter narrows the list | `console` | Pass |
| TC-LIC-06 | 3 | Functional | Suspend, then transfer to another business | `console` | Pass |
| TC-LIC-07 | 3 | Functional | Extend, change plan, resume, revoke and re-issue | `console` | Pass |
| TC-LIC-08 | 4 | Negative | An old version is refused | `console` | Pass |
| TC-LIC-09 | 5 | Negative | No invoice before billing details exist | `console` | Pass |
| TC-LIC-10 | 5 | Functional | Same state: CGST and SGST of 9% each at an 18% setting; a repeat gives the same invoice | `console` | Pass |
| TC-LIC-11 | 5 | Functional | Another state is charged IGST | `console` | Pass |
| TC-LIC-12 | 5 | Boundary | Amounts 0, -1 and 1.001 are refused | `console` | Pass |
| TC-LIC-13 | 6 | Functional | A credit note reverses the invoice | `console`, `browser` | Pass |
| TC-LIC-14 | 7 | Permission | Staff without the permission and business sign-ins are refused | `console` | Pass |
| TC-LIC-15 | 8 | UI | Issue by keyboard; missing name shown beside the field | `browser` | Pass |
| TC-LIC-16 | 8 | UI | No sideways scrolling at 375 px and 1280 px, light and dark | `browser` | Pass |
