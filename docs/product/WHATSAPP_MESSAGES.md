# WhatsApp messages in Marunthagam

Every place Marunthagam sends WhatsApp, the values it fills in, and the ready-made wording. The same list is in the app: **Administration → Integrations → WhatsApp → Templates, usage and cost → Templates → Ready-made templates**.

## Set up once
1. Choose how to send on the WhatsApp page: **WhatsApp Business** (Meta Cloud API) or **Linked phone** (scan the QR code; unofficial, ADR-0032).
2. That is all for a **linked phone**: every message below has ready-made wording that is used until the business writes its own. Screens that ask for a message already have the ready-made one selected and show what the customer will read.
3. For the **Cloud API**, Meta must approve each message first: add it from the library (**Add**, or **Add all**; it starts as **Draft**), register the same words and name with Meta, then mark it Approved.

## Customer consent
Messages go only to a customer who agreed. Record it on **Add customer**, the counter's new or edit customer dialogs, **Edit customer**, the **WhatsApp messages** card on the customer's page, or beside **Send on WhatsApp** on a bill. Anyone who can add customers or manage reminders may record it; every change is audited. Payment reminders do not need to be on.

## Attached PDF
| Message | Attached |
|---|---|
| Bill shared, bill with a feedback link | the bill (A4, the fields of the print design; no QR codes) |
| Payment reminder | the bill that is due, when it is a posted sales bill |
| Account statement | the statement |

- A **linked phone** sends the PDF with the words as its caption. It needs the gateway of this release; an older one sends the words alone.
- **Cloud API:** register `bill_ready`, `bill_feedback`, `payment_reminder` and `account_statement` with a **Document** header, or WhatsApp refuses the file and Marunthagam sends the words alone.
- The bill lists the medicines bought, so it goes only to the customer it belongs to, with their WhatsApp consent. Letters outside English print as "?" in the PDF.

## The messages
| Message | Template name | Values in order | Name used | Set up on | Who gets it |
|---|---|---|---|---|---|
| Bill shared with a customer | `bill_ready` | customer name, bill number, total | `bill_ready` until another is chosen | WhatsApp page, Bill message | customer |
| Bill with a feedback link | `bill_feedback` | customer name, bill number, total, link | picked from a list, ready-made preselected | CRM → Feedback | customer |
| Requested medicine is in stock | `meno_stock_available` | customer name, medicine, shop | automatic | CRM → Stock requests | customer |
| Payment reminder | `payment_reminder` | bill number, amount due, due date | automatic | Customer page, payment reminders | customer |
| Account statement | `account_statement` | party name, period, closing balance | automatic | Customer or supplier statement | customer or supplier |
| Refill reminder | `refill_reminder` | customer name | picked from a list, ready-made preselected | CRM → Reminders | customer |
| Dose-time reminder | `dose_reminder` | customer name, medicine, time | picked from a list, ready-made preselected | CRM → Reminders | patient |
| Birthday greeting | `birthday_wish` | customer name | picked from a list, ready-made preselected | CRM → Greetings | customer |
| Anniversary greeting | `anniversary_wish` | customer name | picked from a list, ready-made preselected | CRM → Greetings | customer |
| Festival greeting | `festival_wish` | customer name | picked from a list, ready-made preselected | CRM → Greetings | customer |
| Offer campaign | `shop_offer` | customer name | picked from a list, ready-made preselected | WhatsApp page, campaign | customers who agreed |
| Owner's daily summary | `owner_daily_digest` | see below | automatic | Administration → Notifications → Daily digest | numbers the owner lists |

- "Automatic" names are server defaults; a server that overrides them (`MENO_*_WHATSAPP_TEMPLATE`) needs a template with that name instead.
- **Daily summary:** the library wording is `{{message}}`, the whole summary, and works on a linked phone only. For the Cloud API, create a template with `{{1}}` for the date and one more placeholder for each section chosen.
- Messages to customers go only to those who agreed to WhatsApp.
- A bill saved at the counter for a named customer is sent at once, and the Bill saved window says whether it went. Walk-in bills and bills kept offline are not sent.
- Purchase orders, goods receipts and supplier bills are **not** sent over WhatsApp today. On the purchase side only "requested medicine is in stock" is.
- Marunthagam's own set-up reminders to business owners (Platform → Onboarding) are the platform's templates, not the business's.

## Ready-made wording

`{{shop}}` is the business's display name, filled in when the library is read or copied. Source: `whatsapp_library_template` (`V202612305000`). The daily summary is the whole summary (`{{message}}`).

### Bill shared with a customer

```text
Hello {{1}},

Thank you for shopping with {{shop}}.

Bill no: {{2}}
Amount: Rs {{3}}

Please find your bill attached. We wish you good health.
```

### Bill with a feedback link

```text
Hello {{1}},

Thank you for shopping with {{shop}}.

Bill no: {{2}}
Amount: Rs {{3}}

Please find your bill attached.
Tell us how we did: {{4}}
```

### Requested medicine is in stock

```text
Hello {{1}},

Good news: {{2}} that you asked for is now available at {{3}}. Please visit us soon.

Thank you.
```

### Payment reminder

```text
Hello,

A friendly reminder from {{shop}}: Rs {{2}} is to be paid on bill {{1}}, due on {{3}}.

Please ignore this if you have already paid. Thank you.
```

### Account statement

```text
Hello {{1}},

Please find attached your account statement from {{shop}}.

Period: {{2}}
Closing balance: {{3}}

Please contact us if anything looks different. Thank you.
```

### Refill reminder

```text
Hello {{1}},

It may be time for your refill. Visit {{shop}} or reply to this message and we will help you.

Take care.
```

### Dose-time reminder

```text
Hello {{1}},

A gentle reminder to take {{2}} at {{3}}.

Stay well,
{{shop}}
```

### Birthday greeting

```text
Happy birthday, {{1}}!

Wishing you a healthy and happy year ahead.

Warm wishes from {{shop}}.
```

### Anniversary greeting

```text
Happy anniversary, {{1}}!

Wishing you many more happy and healthy years together.

Warm wishes from {{shop}}.
```

### Festival greeting

```text
Hello {{1}},

Warm festival wishes to you and your family.

From all of us at {{shop}}.
```

### Offer campaign

```text
Hello {{1}},

We have new offers at {{shop}}. Visit us to know more.

Reply STOP to stop these messages.
```

## Writing your own
`{{1}}`, `{{2}}` … take the values above, in order. A number the message does not have makes it fail. A linked phone sends the template's **Message text**, or the ready-made wording when it has none; the Cloud API sends the template registered with Meta.

## Adding a message (developers)
A new WhatsApp send needs a row in `whatsapp_library_template` (new migration) with exactly the values it passes, and a row in this table.
