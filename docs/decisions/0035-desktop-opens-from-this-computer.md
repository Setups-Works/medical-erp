# ADR-0035: The desktop app opens from this computer first, and has no local web server

- Status: Proposed
- Date: 2026-12-31
- Deciders: AI agent, asked for by Nitheesh (for review). Extends ADR-0029's rule on staying signed in.

## Context
Nitheesh asked whether the desktop app can work like Tally, "start localhost:9000 and run the app so it will be fast".

The pages already come from this computer: the build is inside the app and is served by the `meno://app` protocol in 1 to 4 ms a
file. A trace of the start showed where the time went instead:

- Four questions to the server, one after another, before anything was drawn (who is it, is set-up done, language, permissions).
- With the server not answering, set-up was asked three times over 3 seconds in front of an empty page.
- The window waited for the first drawn page before it showed.
- The desktop menu was worked out again on every render, which slowed every page change on a slow processor.

Measured on one Apple M5, the built web app, a stand-in API on the same computer with an answer time of 60 ms, 10,000 medicines
in the offline copy. Medians in ms from the start of the process:

| | Window shows | Usable | Billing ready |
|---|---|---|---|
| Before | 700 | 944 | 1,418 |
| Prototype: same pages from `http://127.0.0.1:9000` | 714 | 971 | 1,558 |

## Options
- **(a) Files through our own protocol (today).** Nothing listens on the computer; only our window can use it.
- **(b) A server on 127.0.0.1.** Not faster: the same files and the same questions to the same server. It adds a way in. Every program and every
  web page open on that computer can call the port, so it needs a secret per start, `Host` and `Origin` checks (DNS rebinding), and a plan
  for when the port is taken. Another port is another origin, so what the page keeps would be lost.
- **(c) Open from what the computer holds, ask the server meanwhile.** This is what makes Tally quick: its program and data are on the PC.
- **(d) The whole backend and a database on each PC.** Really like Tally, also for purchases, accounts and reports. It means PostgreSQL and
  Java on each counter, updates, backups, and settling two writers of the same stock. Not needed for speed.

## Decision
(a) with (c). No local web server, and nothing is opened to the local network.

- At a start the app opens as the person kept on this computer (ADR-0029: encrypted, same person and business as the offline copy, within
  its age). Only the frame, the menu and the page come from there.
- The session is asked for at the same moment. Every call waits for its token, so no data shows before the server has agreed.
- A refusal ends the session and goes to sign-in. When the sign-in cookie is another person's, what was kept is erased and the app
  starts again as that person. Permissions and edition are always asked for afresh.
- A locked counter, a signed-out person, practice mode and a browser start as before.
- The window shows at once in the page's own colour. The connection to the server is prepared while the page loads.
- The menu is worked out only when the person's menu or permissions change.

## Consequences
| Medians, ms | Before | After |
|---|---|---|
| Window shows (60 ms server) | 764 | 554 |
| Usable (60 ms server) | 1,015 | 816 |
| Billing ready (60 ms server) | 1,495 | 1,260 |
| Usable (300 ms server) | 1,515 | 878 |
| Billing ready (300 ms server) | 2,454 | 2,301 |
| Usable (server not answering) | 3,955 | 1,030 |
| Billing ready (server not answering) | 4,366 | 1,448 |
| First visit to six pages, processor slowed 4 times | 235 to 349 | 63 to 232 |
| Second visit, the same | 128 to 199 | 56 to 108 |
| Memory with the offline copy loaded | 530 to 667 MB | 537 to 657 MB (no real change) |

+ A slow or missing connection no longer keeps the window empty.
- For a moment the menu may show a page the person lost the right to since the last start. The server refuses its data as always.
- A server that accepts the connection and never answers still holds the pages' data, as before.
- Not measured: a Windows counter PC, the installed app, a start right after switching the computer on, the real server.
