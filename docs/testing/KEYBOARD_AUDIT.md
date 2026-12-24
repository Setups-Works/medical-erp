# Keyboard audit (24-12-2026)

Scope: the 312 workspace pages (`apps/web/src/app/(app)`), each opened in Chromium at 1280 px on the MSW mocks as a new retail owner. **Not covered:** the other 46 pages (sign-in, onboarding, portal, Marunthagam staff, public), pages opened with a record id in the query (they showed their empty or error state), drawers and dialogs that need data first, phones, screen readers and the packaged desktop app. Wholesale-only pages may have shown their edition notice rather than the screen.

## Found across the 312 pages

| Check | Result |
|---|---|
| Looks clickable but not reachable by keyboard | 0 |
| Button, link or field with no name | 1 (medicine name box), fixed |
| Button or link removed from the Tab order | 0 |
| Positive `tabindex` | 0 |
| JavaScript errors while loading | 0 |
| Pages with rows where `↓` did not reach a row | 4: ledger list and held bills fixed; the POS and new purchase invoice grids have their own arrow keys (by design) |

## Added (all screens, from the shared frame)

- Lists and tables: `↑` `↓` `Home` `End` between rows, `↓` from the search box into the list, `[` `]` page, `Ctrl+E` export, `C` / `Alt+C` new.
- Forms: `Enter` next field, `Shift+Enter` or `Backspace` in an empty field back, `Enter` on the last field saves; `Ctrl+S`, `Ctrl+Enter`, `Ctrl+A` save. Drawers, dialogs and "new" pages start in the first field.
- Tally keys: `Alt+G` Go To, `Ctrl+A` accept, `Alt+C` create. `Alt+M` focuses the menu, `F1` opens the shortcut sheet, `Esc` leaves a field. "Skip to content" link.
- Key names follow the computer: ⌘ ⌥ ⇧ on a Mac, Ctrl Alt Shift elsewhere.

The POS counter keeps its own map ([POS_KEYBOARD.md](../design/POS_KEYBOARD.md)).

## Manual test

Tick [KEYBOARD_TEST_SHEET.xlsx](KEYBOARD_TEST_SHEET.xlsx) on a Windows PC and a Mac. The full automated browser suite was not run to the end for this change.

## Still open

- Varthagam ERP publishes no shortcut list; none of its keys are assumed. A list or screenshots from a user would settle it.
- `Space` to select rows works only where rows have checkboxes.
- Tally's voucher keys (`F4`–`F9`) are not mapped: Marunthagam already gives those keys other meanings at the counter.
- Staff pages share the frame but were not tried.
