# ADR-0030: The owner app is a web page, and its phone alerts need the page open (MOB-01)

- Status: Proposed (becomes Accepted when Nitheesh changes this line)
- Date: 2026-12-24
- Deciders: researched and decided by the AI builder
- Changes: [ADR-0008](0008-mobile-deferred.md) (native apps deferred), following [ADR-0028](0028-field-collection-and-camera-count-on-the-web.md)

## Context
MOB-01 (dashboard, approvals, alerts) was listed for a native app that does not exist. Everything it shows already has an endpoint.

## Decision
- `/dashboard/owner`, phone first, on the existing endpoints: home overview, approvals (approve / reject with their own permissions and `If-Match`), notifications, expiry, low stock and customer credit. No new endpoint, table or permission. Each part shows only with its permission; the menu item needs `approval.request.decide`.
- "Add to Home screen" through a web manifest for this page.
- Phone alerts use the browser's Notification API and app badge: while the page is open (also in the background, as far as the phone keeps the tab running) it reads every minute and announces what is new, titles only. The choice is kept per person on that device.
- **No push when Marunthagam is closed.** Web Push needs no provider account, but it needs a VAPID key pair, encrypted payloads (RFC 8291), a subscription table and calls from the server to the browser makers' push services: a new dependency and an outbound path that the tech lead should agree to (AGENTS.md rule 16).

## Consequences
- An owner who has closed Marunthagam hears nothing on the phone until they open it. Email, SMS and WhatsApp alert channels (ADM-04) are the way to reach them then.
- iPhones show notifications only for a page added to the Home screen, and may suspend it in the background.
