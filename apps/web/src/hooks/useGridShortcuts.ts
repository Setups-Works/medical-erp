"use client";

import { useShortcut } from "./useGoToShortcuts";

/** What a transaction screen can do with the grid keys of KEYBOARD_SHORTCUTS.md ("Transaction grids", NAV-05). */
export type GridActions = {
  /** F2: the item search (barcode scan works there too). */
  item?: () => void;
  /** F3: the party, supplier or customer. */
  party?: () => void;
  /** F5: the batch picker of the current line. */
  batch?: () => void;
  /** F10: save and post, or confirm. */
  save?: () => void;
  /** Ctrl+↓: a new line. */
  newLine?: () => void;
};

/**
 * One meaning per key on every transaction screen (purchase entry, goods received, adjustments, sales, transfers,
 * journals): a screen passes only what it has, and the key it has no use for stays with the browser. Ids come from the
 * registry; nobody writes `if (e.key === "F10")` in a screen. Keys from the document, so changing one changes it everywhere.
 */
export function useGridShortcuts(actions: GridActions, enabled = true) {
  useShortcut("grid.item-search-barcode", () => actions.item?.(), enabled && Boolean(actions.item));
  useShortcut("grid.party-supplier-customer", () => actions.party?.(), enabled && Boolean(actions.party));
  useShortcut("grid.batch-picker-for", () => actions.batch?.(), enabled && Boolean(actions.batch));
  useShortcut("grid.save-post-confirm", () => actions.save?.(), enabled && Boolean(actions.save));
  useShortcut("grid.new-line", () => actions.newLine?.(), enabled && Boolean(actions.newLine));
}
