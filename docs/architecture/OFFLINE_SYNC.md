# Offline billing and synchronisation

> The hardest part of Marunthagam. Read fully before touching `apps/desktop/src/offline`, `packages/billing-engine` or the backend `sync` module. Owner: Nitheesh (design) + Kamesh (server) + Meyyarivu (client).

## 0. What is built (DSK-02, POS-15, 24-12-2026)

Sections 1 to 8 are the design. This is what the code does today (ADR-0029, ADR-0033, ADR-0034).

- **Copy:** `GET /api/v1/pos/offline-catalogue` (`sales.bill.create`, the registered device's branch): medicines with sellable batches, rates, GST and cess, barcodes, salts and listed interactions, the person's discount limit per medicine, counter settings. Kept in SQLite, every value encrypted, refreshed while online (every 5 minutes, after a bill and on Sync now). A refresh is `POST /api/v1/pos/offline-catalogue/changes`: the computer sends the hash of each part it holds and gets only the parts that changed. Not billable from after 72 hours or with the clock set back.
- **Counter:** when the server doesn't answer, search and pricing come from the copy (`@marunthagam/billing-engine` `counterBill`, vectors `pricing/counter.json`). Waiting bills reduce the stock shown. Cash, UPI and card; credit to a saved customer the computer knows.
- **Refused offline** because only the server can check or price them: medicines needing a prescription or a schedule register, medicines with no GST rate or whose rate has ended, customers with a health record (or of another state when GST goes by the customer's state), gift vouchers, coupons, offers, loyalty and member benefits, services, kits, substitutes, discount approval, returns above the approval limit, of older bills or of credit bills.
- **Numbers:** each computer has its own INV and CN series per financial year (`D1/26-27/00001`, `R1/…`), made by the server the first time the computer asks and shown on /admin/number-series. The desktop app gives the next number in the same database step that keeps the signed document, so a number is never given twice. The server takes that number, or holds the document back when it is already used or not that computer's; a manager's retry then gives the branch's next number. A bill whose online save got no answer has no number of its own: the server may already have numbered it.
- **Credit:** the copy holds up to 5,000 customers (name, phone, credit left, own discount cap) for people with `party.customer.view`. Credit left counts the waiting bills. A bill that turns out to be past the limit is still posted, since the goods are gone; the people who may grant overrides are told.
- **Returns:** against bills of the last 7 days that were paid in money, and bills still waiting on this computer. Cash refund only, needs `returns.sales.manage`. Sent to the same endpoint as bills with `"kind":"RETURN"` and posted by the ordinary return services on the day it was taken.
- **Held bills:** F6 and F7 work on bills held on this computer; they go to the branch's held bills when the connection returns. Bills held online can't be recalled offline.
- **Bill:** signed, kept in the outbox, printed as a provisional slip with its number. The server applies no offers to a bill priced offline, and holds it back (quarantine) if its total differs.
- **Restart without a connection:** stays signed in as before (no offline password). With a connection the app opens from the same kept session, and the server confirms it meanwhile (ADR-0035). When the connection returns, the counter loads the branch's own settings by itself and the bill being typed stays on the screen.
- **Status bar:** online/offline, the copy's time, waiting bills, Sync now (Ctrl+Alt+S), sync issues (Ctrl+Alt+Y).
- **Not built:** `/sync/push`, offline day-end, the other conflict policies of §5 (a document the server can't post is quarantined for a manager), PIN sign-in.

### On the phone (MF-05)

The phone app has its own, smaller outbox (`apps/mobile/src/offline`): SQLCipher database, key in the Keychain or Keystore. A document is written before its first send and deleted only after the server's answer. It is repeated with the same id after no answer or a 5xx (5 seconds, doubling to 5 minutes) and stops for a person at any other refusal. It takes salesman visits and orders, counted stock, deliveries and bills without patient details. Visits and bills are recognised by their id on the server. Counts and deliveries are not, so after a 409 the phone reads the document and sees whether its own change is there. Offline billing with the phone's own number series comes with MOB-33.

## 1. Scope — what works offline

| Works offline (desktop only) | Online only |
|---|---|
| Retail POS invoice (cash/UPI-recorded/card-recorded/credit to known customer) | Purchases, GRN, imports |
| Held bills | Wholesale credit invoices above credit limit checks* |
| Sales return against an invoice from the same device | Stock transfers, adjustments, stock count |
| Item/batch/customer search, price lookup | Accounting, reports beyond today's device summary |
| Day-end summary for the device | Master data edits, user admin, e-invoice |

\* Wholesale invoices offline are allowed only if the tenant enables it, with a per-device credit cap.

## 2. Local data on the device

SQLite (encrypted with SQLCipher, key in OS keychain via Electron `safeStorage`) holds:

- **Reference snapshot** (read-only, pulled from server): items, batches with available qty for **this branch**, price lists, schemes, tax rates, customers, doctors, settings. Delta-pulled by `updated_at` cursor.
- **Outbox** (written locally): invoices, returns, payments, held bills — each with a client UUIDv7, device id, local document number, status.
- **Local stock ledger**: offline consumption is subtracted from snapshot qty so the cashier sees realistic stock.

## 3. Identity and numbering

- Device registers once (online) → server issues `device_id` + a **dedicated number series block** (e.g. `TBM-D2/24-25/00001…` per device and financial year). Offline invoices are therefore legally numbered without ever colliding.
- All offline rows use UUIDv7 primary keys generated on the device; the server stores them unchanged.

## 4. Sync protocol

```mermaid
sequenceDiagram
    autonumber
    participant D as Desktop sync engine
    participant S as marunthagam-api /api/v1/sync
    participant DB as PostgreSQL
    loop every 30 s when online (and on reconnect)
        D->>S: POST /sync/push {deviceId, batchId, docs[] in local order}
        S->>DB: for each doc: idempotency check (doc uuid)
        alt new
            S->>DB: validate, price/tax re-check, consume stock (may go negative → conflict flag), post
            S-->>D: accepted {uuid, serverNumber?, serverTotals}
        else already processed
            S-->>D: accepted (same result as before)
        else rule violation
            S->>DB: store in sync_conflict
            S-->>D: conflict {uuid, reason}
        end
        D->>S: GET /sync/pull?cursor=…
        S-->>D: changed reference rows + new cursor
    end
```

Rules:

1. **Push before pull.** Order inside a batch is preserved; a batch is processed in one transaction per document (not per batch) so one bad doc doesn't block the rest.
2. **Idempotent by document UUID.** The engine retries forever with exponential backoff (max 5 min); duplicates are impossible.
3. **Server is the authority** for totals: it recomputes with Java `taxation`/`pricing`. If totals differ by more than ₹0.01, the doc is accepted as-is (the customer already paid) **and** a `TOTAL_MISMATCH` conflict is raised for review — this means a bug in `billing-engine` parity.
4. **Never silently overwrite.** Conflicts go to `sync_conflict` and show in the manager's "Sync issues" screen.

## 5. Conflict policies

| Conflict | Policy |
|---|---|
| Stock went negative (another counter sold the same batch) | Accept sale (goods already left), record negative balance, raise `NEGATIVE_STOCK` for manager to adjust/transfer |
| Batch expired between snapshot and sale | Should be blocked locally; if it reaches server: accept + `EXPIRED_BATCH_SOLD` compliance alert |
| Price changed on server after snapshot | Accept device price (that's what customer paid), log `STALE_PRICE` info |
| Customer credit limit exceeded | Accept, flag `CREDIT_LIMIT` for the manager |
| Item deleted/blocked on server (e.g. banned drug) | Accept, flag `BLOCKED_ITEM` (high severity) |
| Reference data edited locally | Impossible by design — reference data is read-only on device |

## 6. Security

- Device must be registered by a Branch Manager; it can be revoked (server rejects its pushes, app wipes local data on next connect).
- Offline login: the user must have logged in online on this device within the last N days (tenant setting, default 3); a salted hash of a PIN is cached, not the password.
- Local DB encrypted; logs never contain patient names or prescription details.

## 7. Parity testing

`packages/billing-engine` and Java `taxation`/`pricing` both run every JSON case in `contracts/test-vectors/**`. CI fails if either disagrees. Adding a scheme type or tax rule = add vectors first.

## 8. Health indicators (shown in the desktop status bar)

`Online · synced 12s ago` / `Offline · 37 bills waiting` / `Sync issue — 2 conflicts`. Managers get a notification if a device hasn't synced in 24 h.
