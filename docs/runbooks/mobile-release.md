# Release the phone app

Owner: Jeeva. For anyone who makes a test build, puts a version in the stores, or has to stop one.

Status on 2 January 2027: the settings and workflows are in the repo. The accounts below do not exist yet, so no build has been made.

| I want to | Go to |
|---|---|
| Give the team a build to try | [Test build](#test-build) |
| Put a version in the stores | [Store release](#store-release) |
| Stop a bad version | [Stop a bad release](#stop-a-bad-release) |
| Do this for the first time | [Set up once](#set-up-once) |

## How it fits together

- **Expo's build service (EAS)** builds the app and keeps the signing keys. No key is in git or on GitHub. `pnpm check:hygiene` fails when one is added.
- **`apps/mobile/eas.json`** has three profiles:

| Profile | App | Server | How it is installed |
|---|---|---|---|
| `development` | Marunthagam Local | Your choice | From a link. For developers: printer, encrypted data, push |
| `test` | Marunthagam Staging | Staging | From a link |
| `store` | Marunthagam | Production | From the stores |

- **Server addresses** are not in `eas.json`. They are variables at Expo, one set for each of `development`, `preview` (used by `test`) and `production`.

## Set up once

Accounts, made by the owner:

1. **Expo**: an organisation account.
2. **Apple Developer Program**, as an organisation.
3. **Google Play Console**. A personal account made after 13 November 2023 must first run a closed test with 12 people for 14 days ([Google](https://support.google.com/googleplay/android-developer/answer/14151465)).
4. **Sentry**: one project of the type React Native.

Then, from `apps/mobile` on one computer:

```
npx eas-cli@28.5.0 login
npx eas-cli@28.5.0 init        # makes the Expo project and shows its id
```

`init` cannot write into `app.config.ts`. Put the id and the account name in `.env.local` as `EXPO_PUBLIC_EAS_PROJECT_ID` and `EXPO_OWNER`, then save the variables at Expo. Repeat for `preview` and `production`, each with its own address:

```
npx eas-cli@28.5.0 env:set preview --name EXPO_PUBLIC_API_URL --value https://… --visibility plaintext
```

| Variable | Visibility | Needed for |
|---|---|---|
| `EXPO_PUBLIC_API_URL` | plaintext | Every build. Without it `test` and `store` stop with an error |
| `EXPO_PUBLIC_EAS_PROJECT_ID`, `EXPO_OWNER` | plaintext | Every build, push |
| `GOOGLE_SERVICES_FILE` (`--type file`) | sensitive | Push on Android |
| `EXPO_PUBLIC_SENTRY_DSN` | plaintext | Crash reports |
| `SENTRY_ORG`, `SENTRY_PROJECT` | plaintext | Line numbers in crash reports |
| `SENTRY_AUTH_TOKEN` | secret | The same. Without it, builds with the two above fail |

First build of each profile and platform, by hand, because Expo asks about the keys. Choose "let Expo handle it":

```
npx eas-cli@28.5.0 device:create                          # each iPhone that will test
npx eas-cli@28.5.0 build --profile test --platform android
npx eas-cli@28.5.0 build --profile test --platform ios
```

On GitHub: the secret `EXPO_TOKEN` (a robot user's access token from Expo) and the variables `EXPO_PUBLIC_EAS_PROJECT_ID` and `EXPO_OWNER`.

Keep a copy of the Android upload key outside Expo, in the company's password store: `eas credentials --platform android`, then download. Never in the repo folder.

## Test build

1. GitHub → Actions → **Mobile build** → Run workflow: branch `develop`, profile `test`. GitHub shows the workflow only once it is on `main`; until then run `eas build` by hand as above.
2. The run's summary has a link for each phone. Wait until the page says the build is finished, then send the link.
3. **Android:** open the link, install, and accept the warning about apps from outside the store.
4. **iPhone:** works only on iPhones added with `eas device:create` before the build. A new iPhone needs a new build. With a new Apple membership it can take up to 72 hours ([Expo](https://docs.expo.dev/build/internal-distribution/)).

Anyone with the link can install the build. To ask for a sign-in, switch off "Unauthenticated access to internal builds" in the Expo project's settings.

Try on one Android phone and one iPhone: sign in as an owner, a cashier and a salesman, and check the menu of each.

## Store release

**Version numbers.** `version` in `apps/mobile/package.json` is what people see, such as 1.2.0. Raise it in a pull request. The build number behind it is counted by Expo and never set by hand.

1. Raise `version`, merge, and release `develop` to `main` as usual. The backend goes first: the app must never need an endpoint that production does not have.
2. Run the Maestro flows: `pnpm --filter mobile flows`.
3. Actions → **Mobile build**, branch `main`, profile `store`.
4. Try that same version on real phones first: TestFlight on iPhone, internal testing on Android.
5. Send it:

```
npx eas-cli@28.5.0 submit --platform android --profile store --latest
npx eas-cli@28.5.0 submit --platform ios --profile store --latest
```

- **Google:** it arrives as a draft in internal testing. In Play Console promote it to production with a **staged rollout**, for example 10 %, then 50 %, then all. The first version ever cannot be staged. The app must exist in Play Console, and Expo needs a Google service account key (`eas credentials --platform android`).
- **Apple:** choose the build in App Store Connect, switch on **Phased Release for Automatic Updates**, and send it for review. It reaches 1, 2, 5, 10, 20, 50 and 100 % over 7 days. Anyone can still update by hand. Expo needs an App Store Connect API key (`eas credentials --platform ios`).

6. Look at Sentry and at support messages before each bigger step.

Both stores ask what data the app collects. Crash reports: see [What a crash report holds](#what-a-crash-report-holds). The answers for the other data come from `docs/compliance/COMPLIANCE.md`.

## Stop a bad release

An installed app never goes back to an older version. Stop it from spreading, then release a higher version with the fix.

| Where | Stop it | People who have it |
|---|---|---|
| **Google**, still rolling out | Play Console → Production → Releases → Manage rollout → **Halt rollout** | Keep it |
| **Google**, already at 100 % | Follow [Halting a fully rolled-out release](https://support.google.com/googleplay/android-developer/answer/16285429) | Keep it |
| **Apple**, phased | The version → Phased Release for Automatic Updates → **Pause Phased Release**, for 30 days in total. Updating by hand still works | Keep it |
| **Apple**, worst case | Pricing and Availability → **Remove App From Sale**. Takes up to 24 hours, and stops new shops too | Keep it |
| **A test build** | Delete it on its Expo page, so the link stops | Keep it |

Then:

1. Can the server stop the harm? A switched-off permission or setting works at once, for every version.
2. Fix it: `hotfix/…` from `main`, raise `version`, and go through [Store release](#store-release) with a smaller first step.
3. Write it down with `incident-template.md`.

Sources: [Google, staged rollouts](https://support.google.com/googleplay/android-developer/answer/6346149) · [Apple, phased release](https://developer.apple.com/help/app-store-connect/update-your-app/release-a-version-update-in-phases) · [Apple, availability](https://developer.apple.com/help/app-store-connect/manage-your-apps-availability/manage-availability-for-your-app-on-the-app-store), read on 2 January 2027.

## A signing key or token got out

- **`EXPO_TOKEN`, App Store Connect key, Google service account key, `SENTRY_AUTH_TOKEN`:** revoke it where it was made, make a new one, save it in the same place.
- **Android upload key:** ask for a reset in Play Console under app signing. Installed apps are not affected, because Google signs what people get.
- **Apple certificate:** revoke it at Apple, then `eas credentials --platform ios` makes a new one.
- A key that was in git counts as lost, even after the file is removed.

## What a crash report holds

Only in `test` and `store` builds, and only with a DSN. It holds the kind of error, the lines of our code, the screen's name in the menu, the app version, and the phone's model and system. It never holds a person, a request, typed text or our own error messages. The list is in `apps/mobile/src/crash/scrub.ts`, with a test.

A crash in the phone's own code (not JavaScript) is sent by Sentry's native part and does not pass through that list. For those, nothing about the person or their actions is collected in the first place. In Sentry, also switch on **Data Scrubber** and **Prevent Storing of IP Addresses** in the project's security settings.
