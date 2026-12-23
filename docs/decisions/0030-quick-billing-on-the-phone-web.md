# ADR-0030: Small-shop quick billing is a phone web page with Web Bluetooth printing (MOB-06)

- Status: Proposed (becomes Accepted when Nitheesh changes this line)
- Date: 2026-12-24
- Deciders: researched and decided by the AI builder
- Changes: [ADR-0008](0008-mobile-deferred.md) (native apps deferred), following [ADR-0028](0028-field-collection-and-camera-count-on-the-web.md)

## Context
The page list put quick billing in an Android app that does not exist. A small shop needs to bill from a phone and print on a pocket Bluetooth receipt printer.

## Decision
- `/sales/quick-bill` is a phone-first web page on the counter's existing API (`/api/v1/pos/*`); the server prices and posts every bill. Walk-in bills only: saved customers, prescriptions, offers, credit, vouchers, services and held bills stay on the counter screen.
- **Printing** uses Web Bluetooth (Chrome on Android) and ESC/POS. The GATT service and characteristic ids, the write size, the pause and the paper widths are server configuration (`meno.sales.bluetooth-printer`), sent with the counter's options. Each print is recorded as a copy, so a second one says "Duplicate copy". Where the browser has no Bluetooth, the bill is printed with the phone's print dialog or shared.
- **Offline:** a phone browser has no keystore, so no copy of stock, prices or people is kept and nothing is priced offline. Only a bill the server had already priced, whose save got no answer, is kept: ids, quantities, discounts and the payment split under the bill's Idempotency-Key, in local storage, unencrypted because it holds no patient, customer or sign-in data. As in ADR-0029, medicines needing a prescription or a schedule register (`PosQuote.onlineOnlyItemIds`), credit and vouchers are never kept. A bill kept on an earlier day is sent only when a person says so, because the server dates it on arrival; a refused one stays with the reason.

## Consequences
- No Bluetooth printing on iPhones (no Web Bluetooth), nor with printers that only speak classic Bluetooth (SPP): they need the phone's print dialog.
- The printer's built-in fonts print plain characters only; Indian scripts and "₹" do not print (the rupee sign becomes "Rs").
- The page does not open without a connection (no service worker). Billing through an outage needs the desktop counter.
- A kept bill is lost if the browser's data is cleared before it is sent; the screen says so.
- The default printer ids are the ones widely used by BLE thermal printers (confidence B, not tested here against hardware).
