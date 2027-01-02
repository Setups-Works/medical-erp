# Build a mobile screen

One screen, one developer, one branch, one pull request. It runs through the Hub like a web page.

## Before you start

- The foundation parts the screen needs are merged: `npm run agent-task -- mobile` from `project-management/`.
- You have read `apps/mobile/AGENTS.md` and the screen's section in [SCREENS.md](SCREENS.md).
- You have opened the web screen that does the same work. Its rules and wording are the starting point.

## Steps

1. **Take it.** `npm run agent-task -- start-page "mobile:/bill/new"`. This creates the two cards under your name and prints the brief.
2. **Branch** from the newest `develop`: `feature/<BE#>-mobile-<screen>`.
3. **Check the endpoints** in the brief against the mock-up. Something missing is added in the module that owns it, with validation, audit, a cross-tenant test, and OpenAPI and `api-client` regenerated.
4. **Data.** Hooks in `src/features/<area>/queries.ts`, typed by `api-client`. What the brief says under "Without a connection" uses `withCopy` for lists and the outbox for writes: `apps/mobile/AGENTS.md`.
5. **Rules** as plain functions with a unit test each. Form rules come from `@marunthagam/validation`.
6. **Screen** from `src/ui`. Match the mock-up in `project-management/public/mobile/`.
7. **Menu.** The entry is already in `src/access/menu.ts`. Set `built: true` on it and add the file to `SCREENS` there.
8. **States.** Loading, empty, error, no permission, no connection, and a saved copy with its age.
9. **Tests.** Rules, the screen, and one Maestro flow for the main path: `tests/flows/<menu key>.yaml`, with the answers it needs in `tests/flows/server.mjs`. Every screen in `SCREENS` is also opened by `tests/screens.test.tsx`; you add nothing for that.
10. **Try it** in Expo Go on a small and a large phone, light and dark, with the largest text size, and with the network switched off halfway.
11. **Docs.** `apps/mobile/AGENTS.md` and `docs/planning/CURRENT_STATE.md`.
12. **Pull request** into `develop` with `Hub tasks: #<BE> #<FE>`, then `finish-page`, then merge as in root `AGENTS.md` §8.

## Checks

```
pnpm --filter mobile typecheck && pnpm --filter mobile test
pnpm --filter mobile flows                        # iPhone simulator, Maestro
pnpm check:design && pnpm check:hardcode && pnpm check:api
node scripts/mobile/build-plan.mjs --check
cd backend/marunthagam-api && ./mvnw verify      # only when the backend changed
```

## How a screen is laid out

- One main action, at the bottom, within reach of the thumb.
- The figure people came for is at the top.
- Lists show two lines: what it is, then batch, date or mobile. The amount is on the right.
- Filters are a short row of choices, not a form.
- A long form is split into steps, and each step is kept.
- Wide tables do not fit. Show the total, a short list, then the detail.
- Scanning comes before typing wherever there is a pack.

## Changing the plan

Edit `docs/mobile/screens.json` and run `node scripts/mobile/build-plan.mjs`. It checks every endpoint and permission against the code, then rewrites `SCREENS.md`, the lists in `PAGES.md`, `FEATURES.md` and `PHASE_PLAN.md`, and the Hub's copy. A new screen also needs a mock-up in `project-management/public/mobile/<key>.webp`.
