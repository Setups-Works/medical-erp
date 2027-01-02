---
name: build-mobile-screen
description: Build one part of the Marunthagam phone app (a foundation part MF-01 to MF-08, or one screen with a mobile:/ route) and hand it to review. Use when the developer says "build the <X> mobile screen", "do MF-03", "start the mobile app", names a mobile:/ route, or pastes a prompt from Hub → Mobile app. For a web page use build-page instead.
---

# Build a part of the mobile app

1. From `project-management/`: `npm run agent-task -- mobile`. Take what the developer named, else the NEXT line. Never take a part somebody else holds.
2. Foundation before screens: a screen waits until the parts it needs are merged.
3. Foundation part: `npm run agent-task -- mobile MF-01` (brief and card number), then `start <card#>`. Follow its section in `docs/mobile/FOUNDATION.md`. Screen: `npm run agent-task -- start-page "mobile:/…"`, then follow `docs/mobile/BUILD_A_SCREEN.md`.
4. Something it needs is not merged: build that part first, on its own branch and pull request.
5. Branch from the newest `develop`. Read `apps/mobile/AGENTS.md`, the brief's files and the web screen that does the same work.
6. Build everything under BUILD or SHOWS and DOES. Reuse the endpoints in the brief. A missing one goes in the module that owns it, with a cross-tenant test and OpenAPI + `api-client` regenerated.
7. Run the checks the brief prints. Anything that needs a real phone and was not tried on one is written as not checked.
8. One pull request into `develop` with the `Hub tasks:` line. Then `review <card#>` for a foundation part, or `finish-page "mobile:/…"` for a screen. Merge per root `AGENTS.md` §8.

Never check a role name, never put a colour value or secret in the app, never work out tax on the phone outside `billing-engine`. No AI attribution.
