# ADR-0036: One mobile app for every role

- Status: Accepted
- Date: 2027-01-02
- Deciders: Nitheesh. Replaces ADR-0008. Builds on ADR-0024, 0028, 0030, 0031, 0033 and 0034.

## Context
ADR-0008 left the phone app for later. Since then the phone work was built as web pages: owner overview, salesman orders, collections, quick bill and stock count. They work, but a browser page cannot do four things shops ask for: alert an owner while it is closed, print to a Bluetooth printer from an iPhone, scan with the iPhone's camera, and keep bills safely on the phone without a connection, because a browser has no secure place for the key.

Two groups also have no computer at all. Many small medical shops run on a phone, and a distributor's salesmen and delivery staff are on the road.

## Decision
- **One app, named Marunthagam**, for Android and iPhone, built with Expo (React Native) in `apps/mobile`. No separate owner, retailer or salesman app.
- **The sign-in decides the screens.** Permissions and the business edition build the menu. Role names are never checked. The server checks every call again.
- **The same backend.** The app is another client of `/api/v1`, through `packages/api-client`. It shares `validation` and `billing-engine`. Its parts are native, drawn from the same design tokens as the web.
- **A limited set of features.** Daily work is on the phone. Configuration, imports, GST returns and the books stay on the computer.
- **The refresh token lives in the phone's secure store.** The API gets an additional, app-only way to hand it over. Rotation and reuse detection stay as they are.
- **Offline in two steps.** First: reading saved copies, and sending salesman orders, stock counts and delivery proofs later. Then: full offline billing, with the phone registered as a device and its own number series (ADR-0034).
- **The phone web pages stay** for people who do not install the app.
- It is its own phase, **P8**, so it does not reopen P7.

## Considered
| Option | Why not |
|---|---|
| Separate apps for owner, shop and salesman | Three store listings and three releases for one code base. People with two jobs would need two apps. |
| The web app in a native wrapper | Quick to start, but the web screens were made for wide tables and keyboards, and offline storage would be a second design. |
| Flutter, or native Kotlin and Swift | Cannot reuse the TypeScript API client, validation or billing engine. Tax rules would exist a third time. |
| Web pages only | The four gaps above remain. |

## Consequences
- A shop can run without a computer, and an owner hears about an approval at once.
- A second set of interface parts to maintain. The generated tokens and the kit screen keep it in step with `packages/ui`.
- New backend work: the app session, push tokens and a push sender. Nearly everything else exists.
- Store accounts, signing keys and review times become part of a release.
- Permissions must be right before go-live: they now decide the whole app.
