# apps/mobile: AGENTS.md

The Marunthagam phone app for every role: Expo (React Native), TypeScript strict. Decision: [ADR-0036](../../docs/decisions/0036-one-mobile-app-for-every-role.md). **The app shell (MF-01) and the design kit (MF-02) exist; sign-in and screens come next.**

Owners: Nitheesh (sign-in, offline, backend parts), Meyyarivu (design kit, screens), Jeeva (builds, signing), Ashok (tests).

## Read first

1. Root `AGENTS.md`, all of it
2. `docs/mobile/MOBILE_APP_PLAN.md`: who sees what, and in which order we build
3. `docs/mobile/FOUNDATION.md` for a part `MF-…`, or `docs/mobile/BUILD_A_SCREEN.md` for a screen
4. `docs/mobile/SCREENS.md`: your screen's section
5. `docs/design/DESIGN_LANGUAGE.md`; for offline work also `docs/architecture/OFFLINE_SYNC.md`

What is free: `npm run agent-task -- mobile` from `project-management/`.

## Rules

1. **One app.** Never fork a screen per role. Show or hide by permission and edition.
2. **Never check a role name.** `src/access/menu.ts` is the only menu. The server's answer is final.
3. **The server decides money, tax, stock and numbers.** Only offline billing works amounts out on the phone, with `@marunthagam/billing-engine`.
4. **Amounts are strings or `Decimal`.** Never a JS number.
5. **Every write has an Idempotency-Key** and survives a double tap. What can wait goes through the outbox.
6. **Posted documents are not edited.** Return, credit note or reversal.
7. **Secrets** only in the secure store. Never in AsyncStorage, logs, crash reports or `EXPO_PUBLIC_` variables.
8. **No patient or prescription data** saved on the phone, in a push, or in a screenshot. Screens that show it are blocked from screenshots and the app switcher.
9. **Parts from `src/ui`, colours from `src/theme/tokens.ts`.** That file is generated. No colour values, no web components. Colour changed in `packages/ui/src/tokens`? Run `pnpm gen:tokens`; a test fails until you do.
10. **Requests only through `@marunthagam/api-client`** and TanStack Query hooks. No hand-written request types.
11. **Same words as the web** for the same thing. Sentence case, no emoji.
12. **Touch targets of 44 points**, screen reader names, and text that follows the phone's size.
13. **Ask for a phone permission when it is used**, and work without it where possible.
14. **A new library** needs a reason in the pull request, and the tech lead's yes when it touches sign-in, money or sync.

15. **Every screen opens in Expo Go.** Native-only parts (Bluetooth, encrypted database, push) load behind an interface and have a fallback. Never fall back to unencrypted storage. Table: `docs/mobile/FOUNDATION.md`.

## Layout

`app/` holds routes only. Code is in `src/`: `access`, `api`, `features/<area>`, `offline`, `devices`, `ui`, `theme`. Full tree: `docs/mobile/FOUNDATION.md`.

## Commands

```
pnpm --filter mobile dev          # scan the QR code with Expo Go
pnpm --filter mobile dev:build    # development build: printer, offline data, push
pnpm --filter mobile typecheck && pnpm --filter mobile test && pnpm --filter mobile lint
pnpm --filter mobile doctor       # do the library versions fit the Expo SDK?
```

First time: copy `.env.example` to `.env.local`. Setup, profiles and the development build: [README](README.md).

## Say what you could not check

An emulator does not prove push, printing, the camera or the secure store. If you had no real phone, write "not checked on a phone" in the pull request.

## Built so far

Add a row here with each pull request.

| Part or screen | Status | Notes |
|---|---|---|
| MF-01 App shell | Built, not checked on a real phone | Expo SDK 58. Start screen shows the build and whether the server answers; MF-03 replaces it. Build settings: `src/config/profile.js`. |
| MF-02 Design kit | Built, not checked on a real phone or on Android | `src/ui` (import from `@/ui`), `src/theme`. See every part: start screen → Open the design kit (`/kit`, development builds only) |

## Design kit

- Start a screen with `<Screen header footer>`. On a screen with the bottom bar, add `aboveBar`.
- Lists: `<Card list>` with `<ListRow>` inside. Headings above a card: `<Section>`.
- Money: `<Amount value="1250.00" />`, always the API's string. Other formatting: `@marunthagam/ui/format`, the same helpers as the web. Never import `@marunthagam/ui` itself: those are browser parts.
- Text: only `<Text>` from `@/ui`, and no fixed height around it. Side-by-side things go below each other from `LARGE_TEXT` on (`src/ui/touch.ts`).
- Icons: add a name in `src/ui/Icon.tsx`, imported from its own file.
- A new part goes in `src/ui`, `index.ts` and the kit screen, with a test.
- The business's own accent colour: `<ThemeProvider accent>`; it is set after sign-in (MF-03).
