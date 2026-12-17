# Module `payment` — AGENTS.md

**Owner:** Nitheesh · **QA:** Ashok · **Phase:** P5 · **Features:** ACC-01, ACC-02, ACC-09

## Purpose
Receipts and payments, allocation to documents, modes, cheques/PDC.

## Owns tables
payment, payment_allocation

## Public API (`payment.api`)
PaymentFacade, OutstandingQuery

## Events published
PaymentRecorded, PaymentReversed

## Allowed dependencies
party::api, tenancy::api

## Error codes
PAYMENT_OVER_ALLOCATED

## Module rules
1. Allocation total ≤ payment amount; unallocated = on-account.

Also follow `backend/meno-api/AGENTS.md` (module template) and root `AGENTS.md` §4. Update this file when you add tables, events or error codes.

## Built so far (P2, business bank accounts, ADM-02, Hub BE #1270, 10-12-2026)
- `GET/POST /api/v1/bank-accounts`, `PUT /{id}` (If-Match): `BankAccountController`, `BankAccountService`, `BankAccountStore`, table `bank_account` (V202612092200, RLS). Permissions `payment.bank.view` (OWNER, ACCOUNTANT) / `.manage` (OWNER); new permission module `payment`.
- The account number (9-18 digits, typed twice) is envelope-encrypted by `BankAccountCipher` (`meno.payment.vault.*`, own keys; 503 `PAYMENT_VAULT_NOT_CONFIGURED` without one) and only the last four digits are ever returned, audited or logged. No endpoint decrypts it for a client. Duplicates are found by decrypting same IFSC + last four under a per-business advisory lock.
- IFSC directory (`platform::api` `ReferenceLookup`) fills bank and branch; unknown IFSC or empty directory: the person types them. The number and IFSC never change (add the new account, switch the old one off), so no maker-checker step here (PTY-20 is about suppliers' and customers' accounts).
- Error codes: `PAYMENT_BANK_{HOLDER,IFSC,NUMBER}_INVALID`, `PAYMENT_BANK_NUMBER_MISMATCH`, `PAYMENT_BANK_{NAME,BRANCH}_REQUIRED`, `PAYMENT_BANK_ACCOUNT_TAKEN`, `PAYMENT_BANK_NOT_FOUND`, `PAYMENT_VAULT_NOT_CONFIGURED`, `PAYMENT_VAULT_DECRYPT_FAILED`.
- Rules (builder's, Prakalya to confirm): who may see and manage; an account is never deleted. Not built: linking an account to the ledger (ACX-15) or to the bill's printed bank details, key re-wrapping on rotation.
- Allowed dependencies today: `audit::api`, `platform::api`.

## Built: supplier bank account (PTY-01, Hub #185, 12-12-2026)
- `GET|PUT /api/v1/suppliers/{id}/bank-account` (If-Match to replace), one per supplier, encrypted like `bank_account`; reads `party.api.SupplierLookup`. Needs `party.supplier.view` / `party.bank.manage` (OWNER, ACCOUNTANT; Prakalya to confirm).
- Not built (PTY-20): several accounts, UPI ID, maker-checker approval of changes.
- Party merge (PTY-31): a supplier's bank account is NOT moved (payment-diversion risk, sealed per supplier id); `PaymentPartyMergeListener` only counts it for the preview. Saving an account for a merged supplier is 409 `PARTY_MERGED`.
