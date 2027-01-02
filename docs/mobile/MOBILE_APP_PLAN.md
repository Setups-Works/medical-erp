# Mobile app plan

One phone app, **Marunthagam**, for retailers, distributors, salesmen and delivery staff. The sign-in decides the screens. Decision: [ADR-0036](../decisions/0036-one-mobile-app-for-every-role.md). Status: **app shell, design kit, sign-in, menu, outbox, camera, printing, push, tests and build settings (MF-01 to MF-08)**. No test build on a real phone yet.

| To do this | Open |
|---|---|
| See every screen and copy its prompt | Hub → **Mobile app** |
| Build the base of the app | [FOUNDATION.md](FOUNDATION.md) |
| Build one screen | [BUILD_A_SCREEN.md](BUILD_A_SCREEN.md) |
| Read what each screen shows, does and calls | [SCREENS.md](SCREENS.md) (generated) |
| Follow the rules while coding | [apps/mobile/AGENTS.md](../../apps/mobile/AGENTS.md) |
| Change the plan | `docs/mobile/screens.json`, then `node scripts/mobile/build-plan.mjs` |

## Who uses it

| Menu | Person | Bottom menu | Main work |
|---|---|---|---|
| Owner | Owner or manager, retail or wholesale | Home, Approvals, Stock, Reports, More | See the day, approve, read reports |
| Retail shop | Counter staff, or an owner with no computer | Home, New bill, Medicines, Customers, More | Bill, return, buy, count, order stock |
| Distributor office | Wholesale manager | Home, Orders, Dispatch, Customers, More | Confirm orders, invoice, send goods |
| Salesman | Distributor's field staff | Home, Route, Collect, My day, More | Visit retailers, take orders, collect money |
| Delivery | Van or bike staff | Home, Deliveries, More | Deliver and prove it |

These five are examples of what permissions produce, not five modes in the code. A person with more permissions gets more entries: the first four fill the bottom bar and the rest go under More. The owner of a shop with no computer therefore has every retail and owner screen in one app.

## How an order travels

```mermaid
flowchart LR
  S[Salesman takes an order at the shop] --> O[Orders received]
  R[Retailer orders in the app] --> O
  P[Retailer portal] --> O
  O --> C[Office checks credit and confirms]
  C --> I[GST invoice with batches]
  I --> D[Pack and dispatch]
  D --> V[Delivered: photo and signature]
  V --> M[Payment collected, receipt shared]
```

The server side of this exists today: field sales visits, distributor orders, sales orders, invoices, delivery challans and receipts. A salesman's order arrives as a **draft**. Nothing leaves stock until the office posts the invoice.

## What is on the phone, and what is not

| Area | On the phone | Stays on the computer |
|---|---|---|
| Masters | View, search, add and edit medicines, customers, suppliers | Import, merge, HSN and tax set-up, price lists |
| Sales | Retail bill, wholesale invoice from an order, return, reprint, share | Quotations, exchange, kits, bulk changes |
| Purchase | Supplier bill with a photo, order from a connected distributor | Purchase matching, landed cost, supplier claims |
| Stock | On hand, expiry, low stock, count | Transfers, adjustments, destruction |
| Money | Receipts, payments, dues | Journals, bank matching, period lock |
| Reports | Sales, profit, stock, expiry, dues, purchase, GST, salesmen | Custom reports, GST returns |
| Administration | Approvals, alerts, first set-up of a shop | Users, roles, settings, audit |

## Stages

Build in this order. A stage is finished when its exit sentence is true on real phones.

| Stage | Result | Finished when |
|---|---|---|
| M0 Foundation | An installable app with sign-in, menu and our look | A test build on one Android phone and one iPhone shows the right menu for an owner, a cashier and a salesman |
| M1 Everyone | Sign in, home, approvals, alerts | An owner approves a request from a push with the app closed |
| M2 Retail shop | A shop with no computer runs on the phone | One shop sets up, buys, bills, returns and counts for a day, and stock and money tie out |
| M3 Distributor | Orders, invoice, dispatch, proof | A retailer's order becomes a posted invoice and a proven delivery, on phones only |
| M4 Salesman | Route, order, collection | An order taken with no signal arrives once, is invoiced and its payment collected |
| M5 Money and reports | Dues, receipts, payments, reports | Every report total equals the web report for the same filter |
| M6 Offline and release | Offline billing, then the stores | Three days offline sync without a lost or doubled bill, and both stores approve the app |

M3 and M4 can run at the same time as M2 when two people are free. The distributor flow needs M3 and M4 together.

## Working together

1. Hub → **Mobile app**, or `npm run agent-task -- mobile` from `project-management/`. Both show what is free.
2. Copy the prompt of one foundation part or one screen and give it to your AI tool. The Hub marks a screen In progress under your name.
3. One branch, one pull request into `develop`. The merge moves the cards.

Foundation parts come first. MF-01 blocks everything, so one person builds it. After it, MF-02, MF-03, MF-06 and MF-08 can run side by side.

## Risks

| Risk | What we do |
|---|---|
| Someone sees a screen they should not | Menu from permissions, a route guard, and the server's own check; a test per menu |
| A lost phone | Secure store, lock after idle time, sign out everywhere, remove the device |
| A bill or order saved twice on a bad network | Id made on the phone, Idempotency-Key, outbox tests that kill the app halfway |
| Phone and web totals differ | The server works out amounts; offline uses the shared engine and test vectors |
| Low-cost phones are slow | Test on a 3 GB Android phone; long lists load in parts |
| Patient details leak | None in pushes, logs, caches or crash reports |
| A store refuses the app | Demo account, privacy text and account deletion ready before M6 |

## Decisions still needed

| Question | Who | Planned answer until decided |
|---|---|---|
| Oldest phones we support | Nitheesh | What the chosen Expo release supports |
| Which printers we promise | Nitheesh | Test two 58 mm models. Many low-cost ones use classic Bluetooth, which an iPhone allows only for certified printers |
| A narrower permission for delivery staff | Kamesh | Today the delivery calls need `sales.challan.manage`, which also lets a person change challans. Add one for delivering only, before M3 ships |
| Store accounts and their owner | Nitheesh | Company accounts, never a personal one |
