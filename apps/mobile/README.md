# apps/mobile

The Marunthagam phone app: one app for retailers, distributors, salesmen and delivery staff. The sign-in decides the screens.

The foundation is built; the screens come next. Decision: [ADR-0036](../../docs/decisions/0036-one-mobile-app-for-every-role.md).

## See it on your phone

1. Install **Expo Go** from the App Store or Play Store. It must support Expo SDK 58.
2. In the repo: `pnpm install`, then copy `apps/mobile/.env.example` to `apps/mobile/.env.local`.
3. `pnpm --filter mobile dev`
4. Scan the QR code, with the phone on the same Wi-Fi as the computer. iPhone: with the Camera app. Android: inside Expo Go.

On an iPhone, Expo Go asks you to sign in to the same Expo account as the computer: run `npx expo login` there first. The simulator does not ask.

iPhone simulator on a Mac: `pnpm --filter mobile dev --ios`.

## Development build

Needed only for the Bluetooth printer, saved offline data and push. Push also needs `EXPO_PUBLIC_EAS_PROJECT_ID` and, on Android, `GOOGLE_SERVICES_FILE` in `.env.local`. Plug in the phone, then run `pnpm --filter mobile build:android` or `build:ios` once. After that, `pnpm --filter mobile dev:build` is enough. The `android/` and `ios/` folders are generated and never committed.

## Three builds

`APP_ENV` picks the build. Each has its own app id, so all three fit on one phone.

| `APP_ENV` | Name on the phone | App id |
|---|---|---|
| `local` (default) | Marunthagam Local | `com.setupsworks.marunthagam.local` |
| `staging` | Marunthagam Staging | `com.setupsworks.marunthagam.staging` |
| `production` | Marunthagam | `com.setupsworks.marunthagam` |

Staging and production stop with an error when the server address is missing or not https. After changing `APP_ENV`, generate the native projects again: `npx expo prebuild --clean`.

## A build for other people

A test build from a link, or a store release: [docs/runbooks/mobile-release.md](../../docs/runbooks/mobile-release.md).

## Read next

- Plan: [docs/mobile/MOBILE_APP_PLAN.md](../../docs/mobile/MOBILE_APP_PLAN.md)
- First step: [docs/mobile/FOUNDATION.md](../../docs/mobile/FOUNDATION.md)
- Rules for people and AI agents: [AGENTS.md](AGENTS.md)
- Mock-ups and prompts: Hub → Mobile app
