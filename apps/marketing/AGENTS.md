# apps/marketing: AGENTS.md

Public website for Marunthagam (pages, copy rules, what is pending: `docs/product/MARKETING_SITE.md`). Not the app: no sign-in, no tenant data, no `@marunthagam/*` imports.

## Look

Taken from the announcement poster (`docs/pitch/story-poster/poster.html`): Geist, white, ink, warm soft grey and one deep
green. The bill panel from the poster (`components/ui/Panel.tsx`) frames every product picture. Only the logo uses Instrument Serif, like the app's
wordmark; the footer name is Noto Sans Tamil. Everything else is Geist. Light theme only. Colours
exist only as tokens in `src/styles/globals.css`; use the Tailwind names (`bg-green`, `text-ink-2`). This differs from the
app's "paper and ink" rules on purpose.

## Folders

```
src/app/         One folder per page; features/[slug] makes a page for each module
src/components/  layout (header, footer, and the page parts below) · ui (buttons, panels) · motion (reveals, counting amounts)
src/features/    home (sliding bill story, highlight cards, the twelve modules by job, each with a drawing) · dashboard (the home page hero, after docs/design/mockups/dashboard-demo.html) · counter (the shop screen on Retail; figures in `shopDay.ts`) · network (link by code, compare distributors; on the home page a card opens the comparison in a pop-up) · ease (medicine list, universal search, keyboard, languages: home sections and a page each) · assistant, move, developers (AI assistant, switching from other software, API: a home section in `home/HomeConnect.tsx` and a page each) · security · standouts · demos (one per module) · pos (practice counter) · forms and lists
src/content/     All copy that is data: site, modules, roles, faq, glossary, integrations, legal
src/lib/         gsap set-up, exact money, page metadata
```

Page parts (`components/layout`): `PageHero` (title over a full-width `stage`, in a panel with `art`, or beside something to use), `Section` (with a
colour band `tone` and an `action`), `SlidePanels` (one open panel, the rest on edge), `CardTrack` (sliding cards), `TwoLists`, `CtaBand` (the street of
shops; the name typed there reaches the form as `?business=`). Demos are soft panels, so put them on white, not on a `soft` band. Vary the parts between pages.

Policies: all in `content/legal.ts`. `/legal/` lists them; privacy and terms keep `/privacy/` and `/terms/`, the rest are `/legal/<slug>/`. State only what is
true and decided. A section that could read as advice, a promise or a partnership gets a one-line disclaimer: `<Section note="…">` or `<Note of="…" />` (texts in `notes`).

Add a module: an entry in `content/modules.ts`, a demo in `features/demos/index.tsx`, and a place and drawing in `features/home/ModuleIndex.tsx` and `ModuleArt.tsx`. The menu, `/features`, its own page and the sitemap follow.

Standout features are in `content/standouts.ts` (home cards with the summary each one opens, and `/different`); their pictures are in `features/home/HighlightArt.tsx`. Describe what they do; don't claim no other
product has them. In the network demos the ranking (`features/network/offers.ts`) mirrors `trade/domain/OfferRank` in the
backend: change them together. Live stock is only for distributors linked on Marunthagam; the copy must keep saying so.

Everyday ease: links in `content/ease.ts`. `content/keys.ts` lists only shortcuts a screen really answers; `content/languages.ts` copies
words from the app's `packages/ui/src/i18n/phrases.ts`. The size of the medicine list (`medicineList`) was given by the owner and is not backed by data in
this repository (ADR-0022): see "Before launch".

The three larger extras are listed in `content/ease.ts` (`extras`). Keep their copy true: the **AI assistant** only reads, is off until the owner accepts a
notice, and needs an AI provider on the server (`docs/architecture/AI_ASSISTANT.md`); rule-based helpers are not called AI. **Switching** reads Excel and CSV exports, never another
program's own files, and the heading names are unconfirmed (R-58): say "example". The makers named there are not partners. **Webhooks** don't cover sales returns.

## Motion

GSAP (`lib/gsap.ts`) for headings, the hero tablets, the slip and the footer. `motion` for state changes
(tabs, menus, offline bills). Reveals use `onceInView`, not ScrollTrigger: its stored positions go stale when a page changes
height. Everything must work, and be visible, with reduced motion and without JavaScript.

## Rules

- **Static export.** No API routes or server actions. The form prepares a message on the visitor's device and posts nothing.
- **Honest copy.** No invented customers, ratings, logos or prices. GST is prepared, checked and exported, never filed.
  Unbuilt features carry `planned: true`; check `docs/planning/CURRENT_STATE.md` before removing one.
- **Exact money.** Demo amounts are whole paise (`lib/money.ts`).
- Medicine salts may be real; brands, people and shops are invented.
- Works at 1280 px and 375 px with no sideways scroll.

## Run

```bash
pnpm --filter marketing dev                               # http://localhost:3041
NEXT_DIST_DIR=.next-build pnpm --filter marketing build   # own folder, safe beside a running dev server
pnpm --filter marketing typecheck
```

## Before launch

- Set at build time: `NEXT_PUBLIC_SITE_URL`, `NEXT_PUBLIC_CONTACT_EMAIL` (default: the address on setups.works), `NEXT_PUBLIC_LEGAL_NAME`,
  `NEXT_PUBLIC_LEGAL_ADDRESS` and `NEXT_PUBLIC_GRIEVANCE_OFFICER` (**pending**: the owner will name the officer, and the law asks for the name; `LEGAL_SOURCES.md`),
  `NEXT_PUBLIC_APP_URL` (shows "Sign in").
- Medicine list (`content/ease.ts`): 250,000+ is backed by the data service's own published count; 100+ brands is the owner's figure. Never name the service on the site. It must be on
  a paid plan and switched on in the product (it is off by default) before the list is promised to customers.
- Confirm the headings in `content/connect.ts` against real exports. Other makers' names: words only, no logos, no comparison, no extra emphasis, disclaimer beside them (`LEGAL_SOURCES.md`).
- Policies were researched, not reviewed by a lawyer (`LEGAL_SOURCES.md` has the sources and open points). Add refund periods once plans are on sale; a share image; a Tamil reader's check of the About page.
