# Test cases: customer credit limit and credit rules

Features: PTY-07, PTY-34, WHS-04. Page: `/wholesale/credit`. Format follows [TEMPLATE.md](TEMPLATE.md), one row per case. Written 21-12-2026 by the builder's AI agent from the code; QA has not reviewed the story or the cases, and nothing here has been run on staging. Synthetic data only.

## User story

As a wholesaler or pharmacy owner, I want each customer's credit limited by value, days, number of unpaid bills and age of the oldest bill, so that I stop lending before the money is at risk, and can still let one bill through when I decide to.

## Acceptance criteria

1. An owner or accountant sets a limit, credit days, most open bills and oldest bill age for a customer, each optional, with a reason. The change is kept in the history.
2. A credit bill (counter credit, wholesale invoice on account, confirmed sales order) is refused when it takes the customer over the limit, when they already hold the most open bills, or when an unpaid bill is older than allowed.
3. An overdue bill stops credit only when the business turns on `credit.block_on_overdue` (off by default).
4. A cash, UPI or card bill is not checked.
5. An authorised person can allow one bill, up to an amount, until a time. It is used once and never lifts stock, prescription or licence rules.
6. Billing shows what the customer owes, open bills, oldest bill, average payment days and what would stop the bill.
7. No business sees another's customers or figures.

## Cases

Result is the automated test only: **Pass** = the named test passed on 21-12-2026, **Not run** = no automated test.

| ID | Criterion | Type | Expected | Automated by | Result |
|---|---|---|---|---|---|
| TC-CRD-01 | 1 | Functional | Change needs a reason, is versioned and appears in the history | `CreditLimitIntegrationTest`, `credit-limit.spec.ts` | Pass |
| TC-CRD-02 | 1 | Boundary | Open bills 0 or 1001 and bill age 0 or 3661 are refused | `CreditLimitIntegrationTest` | Pass |
| TC-CRD-03 | 2 | Negative | Each rule applies only when set; all four can fail together | `CreditBreachesTest` | Pass |
| TC-CRD-04 | 2 | Negative | A wholesale invoice on account is refused over the open-bill and bill-age rules | `CreditLimitIntegrationTest` | Pass |
| TC-CRD-05 | 3 | Functional | No warning while the setting is off; refused once it is on | `CreditLimitIntegrationTest` | Pass |
| TC-CRD-06 | 4 | Functional | A cash, UPI or card invoice with a named customer posts without a credit check | none | Not run |
| TC-CRD-07 | 5 | Functional | One override, one bill, then refused again; a failed posting gives it back | `CreditLimitIntegrationTest` | Pass |
| TC-CRD-08 | 6 | Functional | The new invoice and new order screens show the standing and warnings | none | Not run |
| TC-CRD-09 | 7 | Cross-tenant | Another tenant gets 404 or an empty list; each role gets only what it may | `CreditLimitIntegrationTest` | Pass |
| TC-CRD-10 | 1, 6 | Screen | 1280 px and 375 px, light and dark, no sideways scroll, keyboard reachable | `layout.spec.ts`, `credit-limit.spec.ts` | Pass |
