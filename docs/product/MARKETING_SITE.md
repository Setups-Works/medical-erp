# Marketing site

> Status: **built**, not yet launched. Owner: Nitheesh. Code: `apps/marketing`. Written 24 December 2026.
> Coding rules and folders: `apps/marketing/AGENTS.md`. Legal research: `apps/marketing/LEGAL_SOURCES.md`. The first plan: `LANDING_PAGE.md`.

The public website for Marunthagam. It explains the product to pharmacy owners and distributors, lets them try parts of it in the browser, and invites them to the early list. It is a static site: no sign-in, no tenant data, no cookies, no analytics. Every demo runs on invented sample data on the visitor's own device.

## Pages

52 files are generated, including 12 feature pages and 10 policies.

### Start here

| Page | What it shows | What a visitor can do |
|---|---|---|
| `/` Home | The whole product in one scroll (sections below) | Use the dashboard, compare distributors, follow a bill, drag through a year of expiry, unplug the internet |
| `/early-access/` | How to join the early list | Fill a form that prepares an email on their device |
| `/demo/` | Billing, a supplier delivery, the months going by, the owner's dashboard | Bill medicines, post a delivery, drag the expiry line |
| `/pricing/` | The editions, as a carousel. No prices yet | Pick a business type and open its details |

Home sections, in order: dashboard hero, distributor comparison, a bill's story, standout features, the twelve modules, AI assistant, everyday ease (medicine list, search, keyboard, languages), expiry shelf, switching from other software, the two editions, offline billing, developer API, the rules the product won't break, and the street of shops with the sign-up.

### Product

| Page | What it shows |
|---|---|
| `/features/` | All features, searchable and grouped |
| `/features/<module>/` | One page and one demo for each module: `billing`, `inventory`, `purchase`, `catalogue`, `wholesale`, `gst`, `accounting`, `compliance`, `customers`, `reports`, `administration`, `offline-desktop` |
| `/retail/` | A shop's day, with a counter dashboard that saves bills, keyboard billing, same-salt choices and what each schedule asks for |
| `/wholesale/` | From order to collection, retailer linking, and orders checked for credit, licence and scheme |
| `/network/` | Linking a shop and a distributor with a code, and comparing price, scheme and stock before ordering |
| `/different/` | Features that stand out: linking, a cheaper bill, moving short-dated stock, unusual-pattern alerts, recalls, checking a bill by QR |
| `/offline/` | What works without internet, what waits, and what happens on reconnection |
| `/security/` | Data separation, tamper-evident records, permissions |
| `/roles/` | What each person in the business sees |

### Everyday ease and connections

| Page | What it shows |
|---|---|
| `/medicines/` | The ready medicine list and three ways to add a medicine |
| `/search/` | Universal search (`Ctrl K`) |
| `/keyboard/` | Keyboard billing, changing a key, every shortcut |
| `/languages/` | English, Tamil and Hindi, and what is not translated yet |
| `/assistant/` | The AI assistant, what leaves the shop, and which helpers use no AI |
| `/import/` | Moving from other software with four Excel or CSV files |
| `/developers/` | The API, keys and webhooks |
| `/integrations/` | What connects today and what is planned |

### Company and legal

`/about/` · `/contact/` · `/faq/` · `/glossary/` · `/legal/` (all policies in one place)

Policies: `/privacy/`, `/terms/`, and under `/legal/`: `disclaimer`, `cookies`, `data-processing`, `refunds`, `acceptable-use`, `security-reports`, `accessibility`, `complaints`. Sections that could be read as advice, a promise or a partnership carry a one-line disclaimer.

## Design

- White, ink, warm soft grey and one deep green. Light theme only. Colours are tokens in `src/styles/globals.css`.
- Geist everywhere. Instrument Serif is for the logo only; the large மருந்தகம் in the footer is Noto Sans Tamil.
- Motion uses GSAP and `motion`. Everything stays visible and usable with reduced motion.
- Sections are made to fit one laptop screen, and pages work down to 375 px wide.
- The site differs from the app's "paper and ink" rules on purpose.

## Copy rules

1. No invented customers, ratings, logos or prices. Demo shops, people and brands are invented; medicine salts may be real.
2. GST is prepared, checked and exported. The site never says a return is filed.
3. Anything not built is marked **planned**. Check `docs/planning/CURRENT_STATE.md` before removing the mark.
4. Other software makers appear as plain words, only where needed, with a disclaimer nearby.
5. The outside service behind the medicine list is not named, and the list is not called our own.
6. Tax and schedule are for the pharmacist to confirm. The site gives no medical, tax or legal advice.

## Where to change things

| To change | Edit (in `apps/marketing/src`) |
|---|---|
| Name, email, address, menus, footer | `content/site.ts` |
| Modules and their feature lists | `content/modules.ts` |
| Standout features | `content/standouts.ts` |
| Medicine and brand counts, the "Everyday ease" menu | `content/ease.ts` |
| Import and API copy | `content/connect.ts` |
| Integrations and their status | `content/integrations.ts` |
| Policies and disclaimers | `content/legal.ts` |
| Questions, terms, roles | `content/faq.ts`, `glossary.ts`, `roles.ts` |

## Run and build

```bash
pnpm --filter marketing dev         # http://localhost:3041
pnpm --filter marketing typecheck
pnpm --filter marketing build       # static files in apps/marketing/.next (or NEXT_DIST_DIR)
```

Set at build time: `NEXT_PUBLIC_SITE_URL`, `NEXT_PUBLIC_APP_URL` (shows "Sign in"), `NEXT_PUBLIC_CONTACT_EMAIL`, `NEXT_PUBLIC_LEGAL_NAME`, `NEXT_PUBLIC_LEGAL_ADDRESS`, `NEXT_PUBLIC_GRIEVANCE_OFFICER`.

The repository has no hosting set-up for this site yet.

## Pending before launch

- [ ] **Grievance Officer's name.** The owner will give it. Until then the complaints page says the name is still to be added.
- [ ] Choose the website address and hosting.
- [ ] Confirm what "100+ brands" counts. The 250,000+ medicines figure is below the count the data service publishes.
- [ ] Put the medicine data service on a paid plan and switch it on in the product. It is off by default.
- [ ] Confirm the import headings against real exports from other software.
- [ ] Have native speakers check the Tamil and Hindi text.
- [ ] Add refund and renewal periods once prices are set.
- [ ] Have a lawyer read the policies before taking payments, and prepare the customer and data processing agreements.
- [ ] Add a share image.
