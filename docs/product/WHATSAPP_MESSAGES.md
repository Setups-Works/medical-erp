# WhatsApp messages in MENO

Every place MENO sends WhatsApp, the values it fills in, and the ready-made wording. The same list is in the app: **Administration → Integrations → WhatsApp → Templates, usage and cost → Templates → Ready-made templates**.

## Set up once
1. Choose how to send on the WhatsApp page: **WhatsApp Business** (Meta Cloud API) or **Linked phone** (scan the QR code; unofficial, ADR-0032).
2. Add templates from the library (**Add**, or **Add all**).
   - Linked phone: ready at once (marked Approved).
   - Cloud API: added as **Draft**. Register the same words and name with Meta, then change the status to Approved.
3. For messages marked "choose", type the template name on the screen listed below.

## The messages
| Message | Template name | Values in order | Name used | Set up on | Who gets it |
|---|---|---|---|---|---|
| Bill shared with a customer | `bill_ready` | customer name, bill number, total | choose | WhatsApp page, Bill message template | customer |
| Bill with a feedback link | `bill_feedback` | customer name, bill number, total, link | choose | CRM → Feedback | customer |
| Requested medicine is in stock | `meno_stock_available` | customer name, medicine, shop | automatic | CRM → Stock requests | customer |
| Payment reminder | `payment_reminder` | bill number, amount due, due date | automatic | Customer page, payment reminders | customer |
| Account statement | `account_statement` | party name, period, closing balance | automatic | Customer or supplier statement | customer or supplier |
| Refill reminder | `refill_reminder` | customer name | choose | CRM → Reminders | customer |
| Dose-time reminder | `dose_reminder` | customer name, medicine, time | choose | CRM → Reminders | patient |
| Birthday greeting | `birthday_wish` | customer name | choose | CRM → Greetings | customer |
| Anniversary greeting | `anniversary_wish` | customer name | choose | CRM → Greetings | customer |
| Festival greeting | `festival_wish` | customer name | choose | CRM → Greetings | customer |
| Offer campaign | `shop_offer` | customer name | choose | WhatsApp page, campaign | customers who agreed |
| Owner's daily summary | `owner_daily_digest` | see below | automatic | Administration → Notifications → Daily digest | numbers the owner lists |

- "Automatic" names are server defaults; a server that overrides them (`MENO_*_WHATSAPP_TEMPLATE`) needs a template with that name instead.
- **Daily summary:** the library wording is `{{message}}`, the whole summary, and works on a linked phone only. For the Cloud API, create a template with `{{1}}` for the date and one more placeholder for each section chosen.
- Messages to customers go only to those who agreed to WhatsApp.
- Purchase orders, goods receipts and supplier bills are **not** sent over WhatsApp today. On the purchase side only "requested medicine is in stock" is.
- MENO's own set-up reminders to business owners (Platform → Onboarding) are the platform's templates, not the business's.

## Writing your own
`{{1}}`, `{{2}}` … take the values above, in order. A number the message does not have makes it fail. A linked phone sends the template's **Message text**; the Cloud API sends the template registered with Meta.

## Adding a message (developers)
A new WhatsApp send needs a row in `whatsapp_library_template` (new migration) with exactly the values it passes, and a row in this table.
