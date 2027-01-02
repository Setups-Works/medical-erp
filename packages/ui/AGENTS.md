# @marunthagam/ui — AGENTS.md

Owner: Meyyarivu. The design system. Read `docs/design/DESIGN_LANGUAGE.md` first.

```
src/tokens/      tokens.css (:root palette, dark scheme, accents), theme.css (@theme inline → Tailwind + shadcn vars)
src/components/  shadcn new-york components adapted to tokens (button, input, select, combobox, dialog, confirm,
                 menu, popover, suggest-input, tabs, table (+ DataTable), badge, kbd, date-picker, empty-state, skeleton,
                 segmented, page-header; toasts are sonner in apps/web). display (StatStrip = the KPI figures row, StatusText = dot + status word). Not built yet: sheet, filter-pill
src/patterns/    ListPage, FormPage, ReportPage, DocumentGrid (+ gridNav.ts, the pure keyboard rules)
src/icons/       Icon component mapping names → lucide
src/format.ts    (also `@marunthagam/ui/format`, for the phone app: keep it free of React and the browser) formatMoney (en-IN, ₹), formatQty, formatDate, formatExpiry (MM/yy)
```

Ledger look: `.ledger` (theme.css) restyles tables, lists and report figures under it; the purchase and sales route layouts apply it.

Rules: add shadcn components with the CLI, then replace any default colours/radii/shadows with tokens. New token = add to `tokens.css` (all three schemes) + `theme.css` mapping + DESIGN_LANGUAGE table, approved by Nitheesh. Every component: keyboard accessible, `forwardRef`, `className` merge via `cn()`, story/example in `docs/design/components.md`.

## BarcodeInput (Hub #509)
`BarcodeInput` (+ pure `isScan` / `cleanCode` in `src/scan.ts`): barcode-first text box for POS and purchase. A scan (at least 4 characters, no gap over 50 ms, then Enter; pasting or editing never counts) calls `onScan(code)` and clears the box; typing then Enter calls `onSubmitText(text)`. The 50 ms / 4 character limits are the builder's choice (Meyyarivu to confirm with a real scanner). Item and party search: `Combobox` for short lists, `SearchPicker` (`features/purchase`) for API search, with `browse` from `usePickList` to list everyone first; POS reuses them. `Select` (on Radix Popover, pure rules in `selectSearch.ts`) has its own search bar.

## BarcodeSvg (INV-15, Hub #1295)
`BarcodeSvg` draws a barcode as inline SVG (bars in `currentColor`, scales to its parent) from the pure encoder in `src/barcode.ts` (`barcodeSymbol`, `encodeEan13`, `encodeCode128`; tests `barcode.test.ts`). EAN-13 only for exactly 13 digits with a right GS1 check digit, Code 128 set B (printable ASCII) for every other code. No other symbology (QR is not built) and no dependency.

`src/jsx-runtime.ts`, `src/jsx-dev-runtime.ts` and `src/i18n/translate.ts` translate the web app's text (PLT-18, ADR-0025). They run for every element of every screen: keep them small, and never let them touch `value` or `defaultValue`.
