type KeyHint = readonly [key: string, label: string];

/** Shown under the bill; the rest are behind "?". */
export const MAIN_KEYS: readonly KeyHint[] = [
  ["F1", "Medicine info"],
  ["F2", "Search"],
  ["F3", "Customer"],
  ["F4", "Doctor, prescription"],
  ["F6", "Hold"],
  ["F7", "Recall"],
  ["F8", "Bill discount"],
  ["F9", "Payment"],
  ["F10", "Save & print"],
  ["F12", "Sales return"],
  ["Ctrl Del", "Remove line"],
  ["Alt ↑↓", "Change batch"],
  ["?", "All keys"],
];

export const ALL_KEYS: readonly KeyHint[] = [
  ...MAIN_KEYS.slice(0, -1),
  ["Alt N", "New customer"],
  ["Alt R", "Repeat last bill"],
  ["Alt S", "Same-salt alternatives"],
  ["Alt G", "Lower-price equivalents"],
  ["Alt V", "Services"],
  ["Ctrl L", "Loose quantity"],
  ["+ −", "Quantity up, down"],
  ["↑ ↓ ← →", "Move in the lines"],
  ["Enter", "Back to search"],
  ["Esc", "Close"],
];
