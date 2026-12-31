# Landing page (public marketing site) — plan

> **Built as a multi-page site: see [MARKETING_SITE.md](MARKETING_SITE.md).** This is the first plan, kept for its reasons; the copy rules in §4 still apply. Where the two differ, MARKETING_SITE.md is right.
>
> Original status: proposal. Owner: Nitheesh. Listed in `docs/planning/PRODUCTION_READINESS.md` (P7 launch checklist: "marketing site"), pulled forward so pilot pharmacies have somewhere to land.

## 1. Goal

One public page that explains Marunthagam to a pharmacy owner or distributor in under a minute and gets them to **book a demo / join the pilot**. It is not the app: no login logic, no tenant data, no prices until P7 pricing is decided.

| Visitor | What they must understand | Then |
|---|---|---|
| Retail shop owner (1–10 branches) | Fast counter billing that works offline; expiry and stock under control; see sales from anywhere | Book a demo |
| Wholesale distributor | Orders, schemes, credit control, e-invoice / e-way bill | Book a demo |
| Existing pilot user | Where to sign in | Sign in (→ app) |

## 2. Where it lives

**Recommended: a new `apps/site` workspace** (Next.js static export, same pnpm/Turborepo setup, imports tokens and fonts from `packages/ui`).

- Keeps the ERP bundle (`apps/web`) free of marketing code and SEO concerns.
- Deploys on its own: `meno.<domain>` for the site, `app.meno.<domain>` for the SPA (domain still to be chosen).
- `apps/web` keeps `/` as `HomeRedirect` — unchanged.

Rejected alternative: landing at `/` inside `apps/web`. Simpler, but mixes public pages with the authenticated SPA and makes the desktop (Electron) build ship marketing code.

## 3. Page sections (top to bottom)

1. **Top bar** — Marunthagam wordmark (Instrument Serif, the one allowed place), links: Features · Retail · Wholesale · Offline · Contact, `Sign in` (outline) and `Book a demo` (primary — the one primary on the page).
2. **Hero** — headline "Pharmacy management, simplified." Sub: one platform for medical shops, distributors and chains in India; billing that keeps working when the internet doesn't. CTAs: Book a demo / See how billing works. Visual: a real-looking (fake data) POS screen in paper-and-ink style, keyboard hints visible.
3. **Problems we fix** — four short lines from `VISION.md`: single-PC software, weak expiry control, manual H1 register, painful GST returns.
4. **Two editions** — Retail vs Wholesale cards, shared features underneath (masters, purchase, batch-wise inventory, GST, accounting, reports).
5. **Counter never stops** — offline billing on the desktop app, safe sync later; keyboard-first (F2 search, F9 payment, F10 save & print).
6. **Stock and money are always right** — batch-wise FEFO, expiry alerts, movement ledger, posted bills never edited (credit notes instead), exact GST maths.
7. **Compliance helpers** — Schedule H / H1 / X badges, H1 register, licence expiry, GSTR-1 / 3B **exports** (wording: "prepares and exports", never "files your GST").
8. **Owner view** — today's sales, cash, margin, outstanding from any device.
9. **Security** — tenant isolation, roles and permissions, audit trail, daily backups (only claims that are true at launch).
10. **Pilot / demo CTA** — short form or contact block.
11. **Footer** — © Setups Works, contact, privacy policy, terms.

## 4. Honesty rules for copy

- No made-up customer counts, testimonials, logos or ratings. Add real ones only with written permission from the pharmacy.
- No prices until P7 pricing is approved.
- GST: "prepare, validate, export" — never "auto-file" (AGENTS.md rule 15).
- Compliance: "helps you keep the H1 register" — Marunthagam does not replace the pharmacist's legal responsibility.
- Mobile app is Phase 6: say "coming later", or leave it out.
- Screenshots use invented medicine/party names only — no real customer or patient data.

## 5. Call to action

Phase 1 (no backend work): `Book a demo` opens a `mailto:` / WhatsApp link to the Setups Works contact.
Phase 2 (optional): a lead form that posts to `marunthagam-api` `POST /api/v1/public/demo-requests` (rate-limited, captcha, no tenant). That is a backend task of its own with OpenAPI + tests; do not add a Next.js API route (AGENTS.md rule 1).

## 6. Design

Same "paper and ink" language as the app (`docs/design/DESIGN_LANGUAGE.md`): Geist, tokens only, hairlines, no gradients/glows/big shadows, light + dark, works at 375 px and 1280 px. Marketing allowances: larger display type (up to ~56 px for the hero), more white space. Colour only for status examples inside product shots.

## 7. Technical notes

- Static export, no runtime server; served by Nginx (same as `apps/web`).
- SEO: title/description, Open Graph image, `sitemap.xml`, `robots.txt`.
- Analytics: privacy-friendly, cookie-less (e.g. Plausible / Umami self-hosted) or none at first. No third-party trackers without a decision.
- Lighthouse ≥ 95 on performance and accessibility.
- `pnpm check:design` runs on `apps/site` too.

## 8. Tasks (once approved)

| # | Task | Owner (proposed) |
|---|---|---|
| 1 | Approve this plan and the prototype; pick domain | Nitheesh |
| 2 | Final copy review (pharmacy terms, compliance wording) | Prakalya |
| 3 | Scaffold `apps/site` (Next.js static, shared tokens, CI build) | Frontend |
| 4 | Build sections 1–11 from the approved prototype | Frontend |
| 5 | Product screenshots from the real app with demo data | Frontend |
| 6 | Nginx + DNS + TLS for the site domain | Jeeva (DevOps) |
| 7 | (Optional) demo-request endpoint in `marunthagam-api` | Backend |
| 8 | Privacy policy + terms pages | Nitheesh / legal |

## 9. Open questions

- Domain name for the site and the app.
- Contact channel for demos: email, WhatsApp number, or both.
- Do we show the Hindi / Tamil versions at launch or later (P7)?
