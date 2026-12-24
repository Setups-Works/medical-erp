# Module `channels` — AGENTS.md

**Features:** OMN-02 (the business's own order page), OMN-03 (marketplaces, stock sent back), OMN-04 (WhatsApp orders), INT-06 (order intake). Screens `/orders/online` and the public `/shop/?k=`.

## Rules
1. No stock or money changes here. Accepting an order makes a held bill (`sales::api DraftBills`); billing, tax and schedule checks stay at the counter.
2. Every channel is off until the business confirms its own legal position (R-22).
3. Customer details are sealed (vault `ONLINE_ORDERS`); never log them.
4. An order arrives once per channel and reference. The order page stores only a hash of the customer's reference.
5. The public order page shows no prices and no stock quantities.
6. WhatsApp messages arrive as `notification::api WhatsAppMessageReceived` inside the webhook's transaction.
