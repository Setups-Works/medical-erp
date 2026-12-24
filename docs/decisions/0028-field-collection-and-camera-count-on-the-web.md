# ADR-0028: Field collection and camera stock counting are web pages (MOB-03, MOB-05)

- Status: Proposed (becomes Accepted when Nitheesh changes this line)
- Date: 2026-12-24
- Deciders: researched and decided by the AI builder
- Changes: [ADR-0008](0008-mobile-deferred.md) (native apps deferred), following [ADR-0024](0024-field-sales-on-the-web.md)

## Context
The page list put the collection app and the stock count app in a native app that does not exist. Both need one screen each on a phone.

## Decision
- **Collection** is `/wholesale/collect`, phone first, on the existing `/api/v1/customer-receipts`. A new permission `payment.collection.record` (owner, accountant, sales representative) records a receipt and nothing more: no clear, reverse or bounce. Without `payment.customer.manage` the server limits it to the customers of the salesman linked to the login, that person's branches, receipts they recorded themselves, and a date no older than `meno.fieldsales.late-days`. It needs a connection: a receipt is money and takes its number from the server.
- **Camera scan** is part of the stock audit screen (`/inventory/audit`). It uses the browser's `BarcodeDetector` and adds no library. Where there is none (iOS Safari, several desktop browsers) the same box takes a hardware scanner or typing.
- The web server's `Permissions-Policy` now allows the camera to Marunthagam's own origin (`camera=(self)`); it was off for everyone.

## Consequences
- iPhones cannot use the camera to scan until Safari has `BarcodeDetector`. A decoding library (about 100 kB or more of script or WASM) can be added behind the same component if a pilot needs it.
- A scan of a batch that is not on the count is reported, not added: a count is a snapshot of the stock when it started.
- A representative can record money received; the office still sees every receipt, checks it against what is handed in, and reverses a wrong one. An owner can withdraw the permission through the per-business role overlay (ADR-0019).
