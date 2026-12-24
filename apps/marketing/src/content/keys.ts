/*
 * Keyboard shortcuts that answer in the app today. Sources: apps/web/src/features/pos/shortcuts.ts, config/shortcuts.generated.ts
 * and the screens that use them. The document lists more; add one here only once a screen answers it.
 */
export type Key = { k: string[]; t: string };
export type KeyGroup = { name: string; note: string; keys: Key[] };

export const keyGroups: KeyGroup[] = [
  { name: "At the counter", note: "On the billing screen", keys: [
    { k: ["F1"], t: "Medicine information" }, { k: ["F2"], t: "Find a medicine" }, { k: ["F3"], t: "Customer" }, { k: ["F4"], t: "Doctor and prescription" },
    { k: ["F6"], t: "Hold the bill" }, { k: ["F7"], t: "Bring back a held bill" }, { k: ["F8"], t: "Bill discount" }, { k: ["F9"], t: "Payment" },
    { k: ["F10"], t: "Save and print" }, { k: ["F12"], t: "Sales return" }, { k: ["Alt", "N"], t: "New customer" }, { k: ["Alt", "R"], t: "Repeat the last bill" },
    { k: ["Alt", "S"], t: "Same salt, another brand" }, { k: ["Alt", "G"], t: "Lower the whole bill" }, { k: ["Alt", "V"], t: "Services" }, { k: ["Ctrl", "L"], t: "Loose tablets" },
    { k: ["Ctrl", "Del"], t: "Remove the line" }, { k: ["Alt", "↑ ↓"], t: "Change the batch" }, { k: ["+", "−"], t: "Quantity up or down" }, { k: ["?"], t: "Show every key" },
  ] },
  { name: "On every screen", note: "Wherever you are", keys: [
    { k: ["Ctrl", "K"], t: "Search everything" }, { k: ["Ctrl", "/"], t: "List of shortcuts" }, { k: ["Ctrl", "B"], t: "Show or hide the menu" }, { k: ["Alt", "← →"], t: "Back and forward" },
    { k: ["Ctrl", "Alt", "B"], t: "Switch branch" }, { k: ["Ctrl", "Alt", "L"], t: "Lock the screen" }, { k: ["Ctrl", "Alt", "T"], t: "Light or dark" }, { k: ["Esc"], t: "Close, or step back" },
  ] },
  { name: "Go to a screen", note: "Press G, then the letter", keys: [
    { k: ["G", "H"], t: "Home dashboard" }, { k: ["G", "P"], t: "Counter billing" }, { k: ["G", "I"], t: "Sales invoices" }, { k: ["G", "O"], t: "Sales orders" },
    { k: ["G", "E"], t: "Sales returns" }, { k: ["G", "Q"], t: "Purchase orders" }, { k: ["G", "U"], t: "Purchase invoices" }, { k: ["G", "N"], t: "Goods received" },
    { k: ["G", "K"], t: "Stock overview" }, { k: ["G", "X"], t: "Expiry" }, { k: ["G", "M"], t: "Medicines" }, { k: ["G", "C"], t: "Customers" },
    { k: ["G", "V"], t: "Suppliers" }, { k: ["G", "D"], t: "Doctors" }, { k: ["G", "A"], t: "Ledger groups" }, { k: ["G", "L"], t: "Ledgers" },
    { k: ["G", "B"], t: "Cash and bank" }, { k: ["G", "J"], t: "Journal entries" }, { k: ["G", "W"], t: "Wholesale billing" }, { k: ["G", "R"], t: "Reports" },
    { k: ["G", "T"], t: "GST summary" }, { k: ["G", "Z"], t: "Statutory registers" }, { k: ["G", ","], t: "Settings" },
  ] },
  { name: "Start something new", note: "Press N, then the letter", keys: [
    { k: ["N", "S"], t: "New counter bill" }, { k: ["N", "I"], t: "New sales invoice" }, { k: ["N", "Q"], t: "New purchase order" }, { k: ["N", "U"], t: "New purchase invoice" },
    { k: ["N", "M"], t: "New medicine" }, { k: ["N", "C"], t: "New customer" }, { k: ["N", "V"], t: "New supplier" },
  ] },
  { name: "Purchase and stock entry", note: "The same meaning as at the counter", keys: [
    { k: ["F2"], t: "Find a medicine" }, { k: ["F3"], t: "Supplier or customer" }, { k: ["F5"], t: "Choose a batch" }, { k: ["F10"], t: "Save and post" }, { k: ["Ctrl", "↓"], t: "New line" },
  ] },
  { name: "Desktop app", note: "On the counter computer", keys: [
    { k: ["Ctrl", "Alt", "S"], t: "Sync now" }, { k: ["Ctrl", "Alt", "Y"], t: "Open sync issues" }, { k: ["Ctrl", "Shift", "N"], t: "New window" },
  ] },
];

export const keyCount = keyGroups.reduce((n, g) => n + g.keys.length, 0);
