# ADR-0024: The salesman's field orders run as a web page, with an offline day in the browser (MOB-02)

- Status: Proposed (becomes Accepted when Nitheesh changes this line)
- Date: 2026-12-23
- Deciders: Nitheesh
- Changes: [ADR-0008](0008-mobile-deferred.md), which plans wholesale field sales as an Expo app in P7

## Context
A wholesale salesman visits retailers, checks what they owe and takes orders, often with no signal. ADR-0008 puts this in an Expo app. There is no Expo app yet, and the page list already has `/wholesale/salesman-orders` on the web. Building an app first would add a second client, app store releases and device testing before a single order is taken.

## Options considered
1. **Expo app.** Best offline storage and background sending. Needs the app, its sign-in, its releases and its own tests first.
2. **Web page, online only.** Least work, but MOB-02 asks for offline orders.
3. **Web page with one saved day.** Same screens, sign-in and API as the rest of Marunthagam. The browser may clear its storage, and nothing is sent while the page is closed.

## Decision (proposed)
Option 3, built with these limits:

- An order taken in the field is a **draft sales order**, not a bill. No stock, tax or money moves until the office confirms it, so the offline bill rules (OFFLINE_SYNC.md) are not involved.
- The phone holds a copy of the salesman's own customers, their credit and their usual prices for `meno.fieldsales` offline hours (24). It is deleted when it expires and on sign-out.
- Prices on the phone are only an estimate. The server prices the order when it arrives. If a rate or scheme differs from what the customer was shown, the order is refused and the salesman decides.
- Each visit has an id made on the phone, so sending it twice stores it once.
- A service worker limited to this page keeps the page and static files only, never API answers.

## Consequences
- The API (`/api/v1/field-sales`) knows nothing about the client, so an Expo app can use it unchanged later.
- A visit not yet sent exists only in that browser. Clearing site data loses it; the page says so.
- Someone holding an unlocked phone can read the saved day until it expires (SECURITY.md).
- Collections (MOB-03) and location proof are not covered here.
