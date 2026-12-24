# apps/marketing — AGENTS.md

Public marketing site for Marunthagam. Plan and copy rules: `docs/product/LANDING_PAGE.md`.

## Design source

The **only** design references are the owner's reference page (`Retention SaaS Landing Page.html`) and its spec
`design.md` (Manrope, light 300 display type with negative tracking, monochrome + one yellow→orange accent, squarish
4px buttons, 8px ring-shadow cards, striped illustration panels, product UI drawn in HTML). Don't add visual effects
that aren't in them. This deliberately differs from the app's "paper and ink" rules, so `pnpm check:design` does not
scan this folder. Colours are tokens in `src/app/globals.css` / `pages.css`; components use `var(--…)`.

Motion follows design.md §7: logo-style marquee (pause on hover), rotating metric pill with progress line, products
carousel (centre card in focus, faded neighbours, dots, auto-advance), constellation lines with a travelling pulse,
scroll-in fade + 12px rise (400ms, 60ms stagger), accordion gallery that opens on click. Everything respects
`prefers-reduced-motion`.

## Pages

`/` · `/features` · `/retail` · `/wholesale` · `/offline` · `/security` · `/pricing` · `/pilot` · `/about` ·
`/contact` · `/faq` · `/privacy` · `/terms` (drafts, marked pending legal review) · 404 · `sitemap.xml`.
Added: `/solutions` (roles) · `/gst` (GST + compliance, month-end stepper) · `/integrations` · `/demo` (POS, offline,
dashboard, expiry heatmap, keyboard, time-saved calculator, all on sample data) · `/compare` (from
`docs/product/research/COMPETITOR_AUDIT.md`; Marunthagam is always "planned", ✓ = advertised, dash = not found) ·
`/roadmap` · `/glossary`. Copy for these lives in `src/content/{compare,roadmap,roles,glossary}.ts`.

## Rules

- **Next.js static export**, served by Nginx. No API routes, no server actions, no tenant data, no secrets.
  The contact/pilot forms open the visitor's email app (phase 1); phase 2 posts to `marunthagam-api`, never a Next.js route.
- **Not the app.** No `@marunthagam/ui` / `@marunthagam/api-client` imports; the ERP bundle never ships marketing code.
- **Copy** lives in `src/content/site.ts` and `src/content/features.ts`. Honesty rules: no invented customers,
  ratings, logos, testimonials or prices; GST is "prepare, validate, export", never "file"; later-phase features are
  tagged "Later"; medicine and people names on mock-ups are invented. Demo money maths uses integer paise.
- Works at 1280 px and 375 px with no horizontal scroll.

## Run

```bash
pnpm --filter marketing dev                                  # http://localhost:3041
NEXT_DIST_DIR=.next-build pnpm --filter marketing build      # own folder, so it doesn't break a running dev server
pnpm --filter marketing typecheck
```

## Open before launch

- Real contact email, site URL and app sign-in URL: `contactEmail`, `siteUrl`, `links` in `src/content/site.ts`.
- Legal review of `/privacy` and `/terms`; Open Graph image; final copy review by the BA.
