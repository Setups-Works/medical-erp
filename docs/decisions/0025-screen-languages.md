# ADR-0025: Screens are translated where elements are created, with the English text as the key (PLT-18)

- Status: Proposed (becomes Accepted when Nitheesh changes this line)
- Date: 2026-12-23
- Deciders: Nitheesh

## Context
PLT-18 asks for Tamil and Hindi beside English. The web app has some 5,000 English phrases written directly in hundreds of components, and nothing prepared for translation.

## Options considered
1. **A translation library with keys.** The usual way, and it handles plurals and sentences with values in them. It means editing every screen, and every new screen must follow it.
2. **Translate inside the shared components of `packages/ui`.** Fewer edits, but plain headings and paragraphs in the screens stay in English.
3. **Translate where React elements are created.** `apps/web` compiles its JSX against `@marunthagam/ui/jsx-runtime`, which looks each whole phrase up in a phrase book.

## Decision (proposed)
Option 3.

- `packages/ui/src/i18n/phrases.ts` holds one line per phrase: English, Tamil, Hindi. A phrase that is missing shows in English.
- With English chosen the book isn't loaded and each element costs one check.
- Changing the language draws the app again.
- The phone app (ADR-0036) works the same way with the same book (`apps/mobile/src/language`). Words only the app has are in its own `phrases.ts`. It remembers the last language, so it opens in it without a connection.
- The business has a language (`tenant.language`) and each person may choose their own (`user_language`).
- Bills, dosage and barcode labels, cheques, delivery challans and the schedule registers stay in English: their files opt out with `/** @jsxImportSource react */`.

## Consequences
- New screens are translated by adding phrases to the book, without touching the screen.
- Text with a value inside ("3 bills due on 5 Jan"), messages from the API and pop-up notices stay in English.
- Data that is exactly a phrase in the book (a customer named "Cash") is shown translated on screen. What is stored and what is typed never changes. Add `translate="no"` to an element to stop it.
- A word with two meanings needs a fuller phrase, or stays out of the book.
- Reports printed from the screen follow the reader's language.
