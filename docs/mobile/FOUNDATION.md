# Mobile foundation

How to build the base of `apps/mobile`, part by part. Each part is one Hub card, one branch and one pull request. Prompts: Hub → Mobile app. Brief in the terminal: `npm run agent-task -- mobile MF-01`.

Decision: [ADR-0036](../decisions/0036-one-mobile-app-for-every-role.md).

## Order

```mermaid
flowchart LR
  A[MF-01 App shell] --> B[MF-02 Design kit]
  A --> C[MF-03 Sign-in]
  A --> F[MF-06 Camera, printer, sharing]
  A --> H[MF-08 Tests, CI, builds]
  B --> D[MF-04 Menu and home]
  C --> D
  C --> E[MF-05 Data and outbox]
  C --> G[MF-07 Push]
```

## Choices

| Need | Choice | Why |
|---|---|---|
| Framework | Expo, newest **stable** SDK on the day MF-01 starts | SDK 58 (React Native 0.88) was stable and 59 was in beta on 2 January 2027. Check [the changelog](https://expo.dev/changelog) and write the version in the pull request |
| Viewing the app | Expo Go for everyday work, a development build for native parts | Expo Go needs only a QR code. It cannot load our own native code: see [Expo Go](#expo-go-and-the-development-build) |
| Navigation | Expo Router | Files are routes, as on the web |
| Styling | React Native `StyleSheet` with generated tokens | NativeWind 5, the version for Tailwind 4, was still a release candidate on 2 January 2027 |
| Server data | TanStack Query | Same as the web |
| Forms | React Hook Form with `@marunthagam/validation` | Same rules and messages |
| Money | `decimal.js`, `@marunthagam/billing-engine` | Never a JS number |
| Secrets | `expo-secure-store` | Keychain and Keystore |
| Saved data | `expo-sqlite` with SQLCipher | Encrypted, as on the desktop (ADR-0033) |
| Camera, unlock, push | `expo-camera`, `expo-local-authentication`, `expo-notifications` | Maintained with the SDK |
| Push provider | Expo's push service, off until its access token is set | One address and one call for Apple and Google. Behind the port `PushSender`, so it can be replaced. It sees the phone's address, the kind of thing that waits and the web path, never a name or an amount |
| Receipt printer, print dialog, share sheet | `react-native-ble-manager`, `expo-print`, `expo-sharing` | Built for React Native's new architecture and still maintained; `react-native-ble-plx` is neither. Bluetooth Low Energy only: an older (classic) printer uses the print dialog |
| Builds | Expo's build service (EAS) | Builds for the iPhone without a Mac, keeps the signing keys, gives a link to install |
| Crash reports | `@sentry/react-native`, off until its DSN is set | Maintained, and shows our own line numbers. `src/crash/scrub.ts` lists the little that is sent |
| Tests | Jest with `jest-expo`, React Native Testing Library, Maestro | Rules, screens, whole flows |

Install with `npx expo install`, which picks versions that fit the SDK. Every other library needs a reason in the pull request.

## Expo Go and the development build

Every screen must open in Expo Go. Anyone on the team can then see it by scanning a QR code.

| Part | In Expo Go | In the development build |
|---|---|---|
| Sign-in, menu, lists, forms, reports, camera scan | Works | Works |
| Bluetooth printer | Not available: offer the phone's print dialog | Works |
| Encrypted offline data and the outbox | Kept in memory only, gone when the app closes | Saved, encrypted |
| Push | Not available: My account says so | Works once the Expo project and its keys exist |
| Face unlock on iPhone | Not available: use the password | Works |

Rules:

1. Load a native-only library behind its interface in `src/devices` or `src/offline`, and only when it is there. An import at the top of a screen stops the whole app in Expo Go.
2. Never save offline data unencrypted because encryption is missing. Use memory, and show "Not saved in Expo Go".
3. Work that touches one of the last four rows is tested in the development build before its pull request.
4. Expo Go from the store supports only recent SDK versions. Check that it opens the chosen SDK before MF-01 fixes the version.
5. Shops never use Expo Go. They get the store app or a test build.

To view: `pnpm --filter mobile dev`, then scan the QR code with the phone on the same Wi-Fi. `localhost` on a phone means the phone itself, so set `EXPO_PUBLIC_API_URL` to the staging API or the computer's Wi-Fi address.

## Folders

```
apps/mobile/
  app/                     Routes only, each file renders one screen from src/features
    (auth)/login.tsx
    (app)/_layout.tsx      Bottom bar built from src/access/menu.ts
  src/
    access/                Permissions, edition, menu, route guard
    api/                   Configured api-client, session, secure store
    features/<area>/       Screen, parts, queries.ts, rules with tests
    offline/               Encrypted database, outbox, sync
    devices/               Scanner, printer, share
    ui/                    Design kit
    theme/tokens.ts        Generated, never edited
  tests/flows/             Maestro
  app.config.ts
  AGENTS.md
```

## MF-01 App shell

1. Branch from the newest `develop`. Create the app in `apps/mobile` with the TypeScript template and name the package `mobile`.
2. Keep the workspace's isolated installs, which Expo has supported since SDK 54 ([Expo on monorepos](https://docs.expo.dev/guides/monorepos/)). If a native library fails with them, say which one in the pull request before changing `nodeLinker`: that setting changes the web and desktop installs too.
3. Extend the repo's strict TypeScript settings. Import one function from each shared package and use it in a test, so a broken link fails early.
4. `app.config.ts` reads `EXPO_PUBLIC_API_URL`. Commit `.env.example` only. Everything that starts with `EXPO_PUBLIC_` is readable in the app, so no secret goes there.
5. Three profiles with their own app id: local, staging, production. They can be installed side by side.
6. `pnpm --filter mobile dev` starts for Expo Go. Add `dev:build` for the development build.
7. Check that `pnpm install`, the web build and the desktop build still pass, and that the Vercel build of `apps/web` does not build the app.

## MF-02 Design kit

1. Write `scripts/mobile/build-tokens.mjs`: read `packages/ui/src/tokens/tokens.css`, write `src/theme/tokens.ts` with light and dark values. React Native cannot read `color-mix()`, so work those out in the script. Add `--check` for CI. Commands: `pnpm gen:tokens`, `pnpm check:tokens`.
2. Build the parts listed in the Hub card. Read the web part of the same name first and keep its names and variants.
3. A status is a dot and a word, as in `StatusText`. Amounts use tabular figures.
4. Follow the phone's text size. Rows grow; text is not cut off.
5. Add the kit screen, in development builds only.

## MF-03 Sign-in and session

Today `POST /api/v1/auth/login` returns a short access token and sets the refresh token as an HttpOnly cookie. Keep that for the web.

1. **Backend.** Add an app-only way to receive and send the refresh token in the body. It must be impossible for the web to get the token this way by accident. Same table, same rotation on each use, same reuse detection, same rate limits.
2. Test: rotation, reuse ends the whole family, sign out everywhere, a web call never receives the token, another business's session is refused.
3. **App.** The refresh token goes in `expo-secure-store`, readable only on this phone while it is unlocked. The access token stays in memory.
4. Use `createApiClient` with its hooks for token, branch and device. One refresh at a time: two at once look like reuse and sign the person out.
5. Fingerprint or face unlock protects the app; it does not replace the password. Lock after the idle time from the security policy.
6. Update `docs/security/SECURITY.md`. The tech lead reviews this part before it merges.

## MF-04 Menu and home by permission

1. `src/access/menu.ts` is the only list: key, label, icon, route, permissions, edition, order.
2. Permissions come from `/api/v1/auth/me`, edition from `/api/v1/me/edition`.
3. The first four permitted entries after the order is applied fill the bar, then More. Home is always first. A person who approves gets stock and reports before billing; that follows the approval permission.
4. Opening a route without permission, from a push or a link too, shows a plain message with a way back.
5. Signing out or switching person clears the query cache and the saved copies. Work that is not sent yet stays on the phone, encrypted and hidden from others, and goes when its person signs in again (decided in MF-05: a bill or order must never be lost). Say so first when something is still unsent.
6. Test each of the five menus in the plan, plus a person with two jobs.

## MF-05 Data, errors and the outbox

1. Query defaults: retry reads, never retry a write by itself.
2. Saved copies are few and named: medicines, customers' names and dues, the salesman's day. Each shows its age.
3. An outbox entry holds: id made on the phone (UUIDv7), kind, body, Idempotency-Key, state, attempts, last error. It is written before the first send.
4. Retry after network errors and 5xx with growing waits. A 4xx stops and shows under Needs attention.
5. Test: answer lost after the server saved, app killed while sending, two taps, clock wrong, signed out with entries waiting.
6. Turn Problem Details into text with the same map as the web.

## MF-06 Camera, printer and sharing

1. Scanner: EAN-13, Code 128, QR and GS1 DataMatrix. Split a GS1 code into product, batch and expiry. Typing is always possible.
2. One `Printer` interface, two implementations: Bluetooth receipt and the phone's print dialog. The bill's layout comes from the same source as the web receipt.
3. Ask for the camera or Bluetooth when it is first used, with one sentence on why. A refusal has a way forward.
4. Share the PDF the server made. Do not draw a second invoice layout.

## MF-07 Push notifications

1. Migration: phone push tokens with `tenant_id`, user, platform, last seen, and RLS. Update `DATA_MODEL.md`.
2. Endpoints to register and remove a token, with cross-tenant tests.
3. A sender behind a port in the notification module, off until its keys are set. It follows the person's existing notification choices.
4. The text says what kind of thing waits, never who or how much: "An approval is waiting".
5. A token that the provider rejects is removed.

## MF-08 Tests, CI and builds

1. Jest runs in `pnpm test`; type checks in `pnpm typecheck`.
2. Add `apps/mobile` to `scripts/design/check-design.mjs` and `scripts/guards/check-hardcode.mjs`.
3. CI runs the app's checks when `apps/mobile` or a shared package changes, and `node scripts/mobile/build-plan.mjs --check` always.
4. Maestro flows: sign in, bill, salesman order, approval. A flow comes with its screen: `menuFiles.test.js` fails for a built screen without one.
5. Test builds for the team from a link. Signing keys stay with the build service or in GitHub environments.
6. Write `docs/runbooks/mobile-release.md`: version numbers, signing, store steps, and how to stop a bad release.
7. Crash reports without request bodies, names or numbers.

## Foundation is finished when

A test build on one Android phone and one iPhone signs in on staging and shows the right menu for an owner, a cashier and a salesman. Until someone has held those phones, the foundation is not finished, whatever CI says.
