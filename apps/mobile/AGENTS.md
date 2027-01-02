# apps/mobile: AGENTS.md

The Marunthagam phone app for every role: Expo (React Native), TypeScript strict. Decision: [ADR-0036](../../docs/decisions/0036-one-mobile-app-for-every-role.md). **The app shell (MF-01), the design kit (MF-02), sign-in (MF-03), the menu (MF-04), the outbox (MF-05), the camera, printer and sharing (MF-06), push (MF-07), and tests and builds (MF-08) exist; the screens come next.**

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
pnpm --filter mobile flows        # the whole app on the iPhone simulator, with Maestro
pnpm --filter mobile doctor       # do the library versions fit the Expo SDK?
```

First time: copy `.env.example` to `.env.local`. Setup, profiles and the development build: [README](README.md).

## Say what you could not check

An emulator does not prove push, printing, the camera or the secure store. If you had no real phone, write "not checked on a phone" in the pull request.

## Built so far

Add a row here with each pull request.

| Part or screen | Status | Notes |
|---|---|---|
| MF-01 App shell | Built, not checked on a real phone | Expo SDK 58. Build settings: `src/config/profile.js`. |
| MF-02 Design kit | Built, not checked on a real phone or on Android | `src/ui` (import from `@/ui`), `src/theme`. See every part: sign-in screen → Open the design kit (`/kit`, development builds only) |
| MF-03 Sign-in and session | Built, not checked on a real phone; tech lead review open | `src/api/session.ts`, `src/features/auth`. |
| MF-04 Menu and home | Built, not checked on a real phone or on Android | `src/access`, `src/features/more`; Home itself is below. The screens behind the menu are still to come: they show "not in the app yet". |
| MF-05 Data, errors and the outbox | Built; the encrypted database is not checked in a development build or on a real phone | `src/offline`, `src/api/problem.ts`. Seen under More → Waiting to be sent. |
| MF-06 Camera, printer and sharing | Built; the camera, a Bluetooth printer and the development build are not checked on a real phone | `src/devices`, `src/features/bills/PrintBillSheet.tsx`. Design kit → Scan, print and open |
| MF-07 Push notifications | Built; no real push was sent: that needs the Expo project, the Apple and Google keys and a development build | `src/devices/push.ts`, `src/features/alerts`. Home asks once; My account → Notifications |
| MF-08 Tests, CI and builds | Built; no test build, real phone or real crash report yet: they need the Expo, Apple, Google and Sentry accounts | `tests/screens.test.tsx`, `tests/flows`, `src/crash`, `eas.json`, [runbook](../../docs/runbooks/mobile-release.md) |
| Sign in `/login` | Built, not checked on a real phone | `src/features/auth`. Sign in, unlock, forgotten password, Create a new shop (`/signup`). |
| Home `/home` | Built, not checked on a real phone; the cards lead to screens that are still to come | `src/features/home`. Each person's own figures and work. |
| More and profile `/more`, `/devices` | Built, not checked on a real phone | `src/features/more`, `src/features/account`, `src/language`, `src/theme/choice.ts`. |
| Approvals `/approvals`, `/approvals/[id]` | Built, not checked on a real phone | `src/features/approvals`. Approve, reject with a reason, withdraw, and the document behind the request. |
| Set up my shop `/setup` | Built, not checked on a real phone: the camera, a real SMS and a real email are open | `src/features/setup`. Six steps, from confirming the account to going live. |

## Approvals

- The same inbox and rules as `/admin/approvals` on the web. What both say about a request (its value, its status) is in `@marunthagam/ui/approvals`; the form rules are `approvalRejectForm` and `approvalNoteForm`.
- `approval.request.view` opens the screen. Who may not decide finds it under More with only their own requests: the server cuts the list. `canDecide` from the server shows the buttons, never a check on the phone.
- An answer carries the version that was read, so it counts once. After every answer, a refused one too, the list and Home's count are asked for again.
- Nothing is kept on the phone: a decision is taken on what is true now.
- A new kind of request with a document: one line in `KINDS` (`documents.ts`) with the permissions of that document's own page. Without one the request still shows, with the server's words.
- Never cut a date or time out of `formatInstantInZone`: phones join the two in different ways, and the tests (Node) do not show it.

## Tests and crash reports

- **`tests/screens.test.tsx` opens every screen in `SCREENS`**: with answers, with a failing server and without a connection. It gives each question `{ items: [] }`; a screen that breaks on that breaks for a new shop too.
- **Flows:** `tests/flows/<menu key>.yaml`, one for each built screen. `tests/flows/server.mjs` answers with made-up data, never the staging API. A field's label comes first, so tap `index: 1`.
- Pull requests run `.github/workflows/mobile.yml`. The flows do not run there: run them yourself.
- A screen that breaks shows "Something went wrong" with Try again, and the bar still works (`src/crash/CrashBoundary.tsx`). Every screen already has it.
- `@sentry/react-native` is loaded only in `src/crash/report.ts`. Never send it an error, a tag or a text from elsewhere, and add to `scrub.ts` only what can never name a person.

## Data, errors and the outbox

- **Errors:** `problemMessage(error, fallback)` and, in a form, `applyApiError(error, form.setError)`. The words live in `packages/api-client/src/problem.ts` and are the web's too.
- **A write that needs a connection:** `const { id, renew } = useDocumentId()`, send `id` as `idempotencyKey`, and call `renew()` only after it is saved. Every retry and every tap then means the same document.
- **A write that may wait:** `outbox.submit("visit", { id, label, body })` gives `{ sent: true, answer }`, or `{ sent: false, entry }` when it waits or was refused. It rejects when the phone could not keep it; then nothing was sent. Never tell the person "saved" before it resolves.
- **What may wait** is listed in `src/offline/kinds.ts`, nothing else: visit, bill, count, delivery. An endpoint that does not recognise the Idempotency-Key needs `arrived`, which finds out whether an earlier attempt got through.
- **A bill with patient or prescription details is never kept.** Ask `mayKeep("bill", body)`; when false, save it with `api.post`, with a connection, from the screen.
- Refused (4xx): it stops under Needs attention. `outbox.submit` with the same id and a corrected body sends it again; `entry.problem.details` has the rest of the server's answer, such as the changed prices.
- **Lists to read without a connection:** `queryFn: withCopy("medicines", …)` gives `{ data, savedAt }`; put `<SavedNote at={savedAt} />` above the list. A new list goes into `COPIES` with the names of the fields it keeps. Never a patient's.
- Signing out deletes the saved lists. Unsent work stays, encrypted and seen by nobody else, and goes when its person signs in again; only they can remove it.
- Expo Go has no encryption, so there both live in memory only.
- Tests: `tests/support/native.js` has the phone's database on real SQL. `mockPhone.cipher = false` is Expo Go.

## Camera, printer and sharing

- **Scan:** `<ScanSheet open onClose onCode={async (scanned) => …} />`. `scanned.codes` are the codes to look up, best first (`GET /api/v1/barcodes/lookup`, a 404 means try the next); `batchNo` and `expiryMonth` when the pack says them. Return a sentence to keep the sheet open and show it. `many` keeps scanning. Typing, the torch and a refused permission are already in it.
- What a code means lives in `packages/validation/src/packCode.ts`, for the web too.
- **Print or share a bill:** `<PrintBillSheet invoiceId open onClose />`, offered to people with `PRINT_PERMISSION`. It counts the copy, marks a duplicate and remembers the printer.
- Another paper on a roll: make lines like `packages/ui/src/receipt.ts` does and give them to a `Printer` (`bluetoothPrinter` or `phonePrinter`, `src/devices/printer.ts`). Open it before the server counts the copy. Printer ids, pace and widths come from the server, never from the app.
- **A photo or file to send:** `<PhotoSheet open onClose title name onPhoto />` takes a photo or lets the person choose one or a PDF; `pickFile(…)` chooses any file. Send it with `uploadForm(file, …)`, then call `file.discard()` so that the photo does not stay on the phone (`src/devices/upload.ts`).
- **A CSV from the server:** `shareCsv(api.download(…), "name.csv")`.
- **A PDF:** `sharePdf(api.download(…), "name.pdf")` or `printPdf(…)`. The server draws it; the app never does. The file is removed afterwards, because it can name a patient.
- **Other apps:** `const open = useOpen()`, then `open.upi`, `open.call`, `open.map`, `open.whatsapp`. They say so themselves when no app can open it. A payment counts when the server says so, not when the UPI app opened.
- The Bluetooth library is loaded only in `src/devices/bluetooth.ts`. Import it nowhere else: Expo Go does not have it. Only Bluetooth Low Energy printers work; older ones print through the phone's dialog.
- Tests: set `mockPhone.camera`, `mockPhone.bluetooth` and read `mockPhone.printed` and `mockPhone.shared` (`tests/support/native.js`).

## Push

- The server decides who gets a push and what it says: the kind of thing only ("An approval is waiting"), from the table `push_text`. Nothing in the app makes one.
- A new screen that notices point to gets a line in `src/access/webLinks.ts`: notices carry the web's address, and a tap opens the app's screen for it. No line, or no permission: Home.
- The server ties a phone to one sign-in. The app registers again at every sign-in and stops by itself at every sign-out, with or without a connection (`startPush`).
- `expo-notifications` is loaded only in `src/devices/push.ts`. Import it nowhere else: on Android it stops the whole app in Expo Go.
- `canPush()` is false in Expo Go and without `EXPO_PUBLIC_EAS_PROJECT_ID`.
- Tests: `mockPhone.push` and `mockPhone.expoGo` (`tests/support/native.js`).

## Menu and access

- **A new screen takes three edits:** its file in `app/(app)`, its name in `SCREENS` and `built: true` on its entry, both in `src/access/menu.ts`. Forget one and `menuFiles.test.js` fails (the router shows an empty page for a file that is not in `SCREENS`).
- Test builds show the whole menu, with "Soon" on what is not built. A production build offers only entries with `built: true`.
- The bar: Home, the first three entries the person may open, More. `earlier` moves an entry forward for people who also hold another permission (stock and reports for those who approve). Never a role name.
- The menu entry covers the screens below its route: `/orders/invoice` follows `orders`. `Guard` already wraps every screen, so a screen does not check again whether it may open; it checks only its own buttons, with `useAccess().has("…")`.
- `useAccess().known` is false until the server has answered. That is not "no permission".
- Another person, or nobody, signed in: `src/api/queryClient.ts` clears every answer by itself. Anything you keep outside TanStack Query you clear yourself.

## Session

- `useSession()` gives the person and the status; `api` adds the token, renews it once for all calls, and stops while the app is locked. Never read or store a token anywhere else.
- Every screen under `app/(app)` needs a signed-in person; `app/_layout.tsx` sees to that for the whole folder.
- No signal never signs anyone out; only the server's 401 on a refresh does.
- The lock covers the screen below and keeps it. Use `<Sheet>` from `@/ui`, which closes under the lock; a bare `Modal` would stay on top of it.
- Chosen branch: `chooseBranch` in `src/access/branch.ts`; it goes with every call as `X-Branch-Id`. Only people with `tenancy.branch.view` choose, as on the web. The API does not read that header yet, so a screen that needs one branch sends its id the way its endpoint asks.
- **Create a new shop** makes the account with the web's steps and rules (`SIGNUP_STEPS`, `SIGNUP_CODE_FIELDS` and `startOption` in `packages/validation`), then signs in. Set up my shop (`/setup`) then opens by itself.
- **A server older than the app** answers the app's sign-in with an empty 401. The sign-in says so; deploy the API before you hand out a build that needs it.
- Face ID needs the development build: Expo Go on an iPhone falls back to the password.

## Set up my shop

- `src/features/setup/steps.ts` says which pages make up the six steps, and which page comes next. The server's checklist (`GET /onboarding`) says what is done; the phone keeps nothing, so the person goes on where they stopped, on the phone or the web.
- Each page is a `<StepScreen>` with one button. Save, then `await next()`.
- Fields, texts and limits are the web's: `packages/validation/src/onboarding.ts`, `itemAdd.ts` and `imports.ts`. Change them there.
- **Adding a medicine:** `<ReferenceName>` (`src/features/medicines`) searches the Indian medicine reference while the name is typed, and `referenceToForm` (`packages/validation/src/medicineReference.ts`, the web's too) fills the rest. Use both wherever a medicine is added.
- Books and billing preferences are saved with the server's usual values, shown in words, because going live needs them. Other books, team and devices stay on the computer.
- `/setup` is not in the bar or under More (`fromHome` in `menu.ts`). Home leads to it until the business is live (`src/features/home/SetUpNote.tsx`).
- Flow: sign in as `newOwner@`; the answers are in `tests/flows/setUpServer.mjs`.

## Home

- `homeParts(has, edition)` in `src/features/home/parts.ts` decides which cards a person has, from permissions and the edition. Never a role name. Two jobs give the cards of both; no figures at all gives the person's menu.
- `useHome()` (`queries.ts`) asks for each card by itself, so one that fails does not hide the rest. A part that is not theirs is never asked for, and a 403 takes the card away without an error.
- Every card's figures go through `withCopy`, each with its own entry in `COPIES`. The last bills do not: a bill can name a patient.
- The amounts are the server's. `GET /field-sales/day` gives a salesman's own `orders` and `orderValue` for today; collections come from `totals.paid` of their own receipts.
- `open(path)` in `HomeScreen.tsx` leads a card to its screen. It gives nothing when the person, or a store build, does not have that screen: `useAccess().offers(path)`.
- What asks for attention is one list, `todosFor` in `todo.ts`. A new kind of task is a line there and a card in `queries.ts`.
- `changeText` ("+12.0% vs yesterday") and `barHeights` are the web's too: `packages/ui/src/figures.ts`.
- The counter's and the distributor's credit figures cover all the person's branches; the server has no filter for them. The counter's card says so when one branch is chosen.
- Flow: `tests/flows/home.yaml`. Its answers, and the tests' too, are in `tests/support/home.ts`.

## More, language and theme

- `/more` has the menu that did not fit in the bar, then the person's own choices for this phone. `/devices` lists their sign-ins. Sign out is at the foot of More (`SignOutSection`), not in My account.
- **Write screens in plain English.** `babel.config.js` compiles our JSX against `src/language/jsx-runtime.ts`, which translates whole phrases when an element is created (ADR-0025). A new screen needs only its phrases.
- Add a phrase to `src/language/phrases.ts`, or to `packages/ui/src/i18n/phrases.ts` when the web shows it too. A test fails when one is in both, or when a menu entry has no Tamil or Hindi.
- A sentence with a value inside stays in English, unless you call `translate("…")` from `@marunthagam/ui/i18n` on the words without the value, while drawing. A screen reader's label made of parts needs the same.
- `<LanguageGate>` draws everything again after a change, so what a screen held in its state is gone. The sign-in screens stay in English.
- Something the phone must know before the first screen is drawn: `remembered(slot, …)` in `src/api/remembered.ts`, opened in `app/_layout.tsx`. No secrets in it.
- Light or dark: `chooseTheme` (`src/theme/choice.ts`). Screens only use `useTheme()`.
- After a change the server accepted, call `saveCopy(name, answer)` too, or the phone shows the old answer without a connection.
- The app names itself `MarunthagamApp (iPhone; iOS)`; `deviceName` in `packages/ui/src/sessions.ts` turns that, and what browsers say, into words for the app and the web. Put no version in it: every update would count as a new device.
- Roles are only shown (`roleWords`). Nothing is decided with them.
- Flow: `tests/flows/more.yaml`. Its answers, and the tests' too, are in `tests/support/more.ts`.

## Design kit

- A short choice opened from a row that shows the present one: `<ChoiceSheet>`. A person's first letter: `<Avatar>`.

- Headline figures: `<StatStrip>`; give a figure `onPress` to open what is behind it. `<DayBars>` for the last days, `<Progress>` for how far, `<Tiles>` for shortcuts. `<Header subAction>` makes the line under the title a button.
- Start a screen with `<Screen header footer>`. On a screen with the bottom bar, add `aboveBar`.
- Lists: `<Card list>` with `<ListRow>` inside. Headings above a card: `<Section>`.
- One from a longer list: `<Select>` in a `<Field>`. Two to four short choices: `<Segmented>`. Yes or no: `<Checkbox>`.
- A button that works on one field goes inside it, as on the web: `<Input action={{ title: "Fetch", label, loading, onPress }} />`.
- A date: `<DateInput>`, typed as on the paper and given out as the API writes it. A text with suggestions: `<SuggestInput>`.
- Money: `<Amount value="1250.00" />`, always the API's string. Other formatting: `@marunthagam/ui/format`, the same helpers as the web. Never import `@marunthagam/ui` itself: those are browser parts.
- Text: only `<Text>` from `@/ui`, and no fixed height around it. Side-by-side things go below each other from `LARGE_TEXT` on (`src/ui/touch.ts`).
- Icons: add a name in `src/ui/Icon.tsx`, imported from its own file.
- A new part goes in `src/ui`, `index.ts` and the kit screen, with a test.
- The business's own accent colour: `<ThemeProvider accent>`. The API has no such setting yet, so the app stays green.
