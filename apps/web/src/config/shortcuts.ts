import { SHORTCUTS } from "./shortcuts.generated";

/**
 * The one shortcut registry (NAV-04, KEYBOARD_SHORTCUTS.md rule 1). Every shortcut, its keys and its words come from the
 * document through shortcuts.generated.ts (`pnpm gen:shortcuts`). Screens never test a key themselves: they call
 * `useShortcut(id, handler)` or show `shortcutLabel(id)`. Change a key by changing the document.
 */
export type ShortcutGroup = "global" | "goto" | "create" | "list" | "form" | "grid" | "desktop";

export type ShortcutSpec = {
  id: string;
  group: ShortcutGroup;
  /** As written in the document: "Ctrl+K", "G H", "Alt+← / Alt+→". */
  keys: string;
  action: string;
  route?: string;
  /** The screen at `route` exists. */
  live?: boolean;
  note?: string;
};

export const GROUPS: readonly { group: ShortcutGroup; label: string; hint: string }[] = [
  { group: "global", label: "Everywhere", hint: "Work on every screen." },
  { group: "goto", label: "Go to a screen", hint: "Press G, then the letter, within 1 second." },
  { group: "create", label: "Create new", hint: "Press N, then the letter." },
  { group: "list", label: "Lists", hint: "On every list screen." },
  { group: "form", label: "Forms and documents", hint: "Masters, vouchers, purchase and sales invoices." },
  { group: "grid", label: "Transaction grids", hint: "Purchase entry, sales invoice, transfers, journals." },
  { group: "desktop", label: "Desktop app only", hint: "Not available in the browser." },
];

export const ALL_SHORTCUTS: readonly ShortcutSpec[] = SHORTCUTS;

export const shortcutById = (id: string): ShortcutSpec | undefined => ALL_SHORTCUTS.find((s) => s.id === id);

export const shortcutsIn = (group: ShortcutGroup): ShortcutSpec[] => ALL_SHORTCUTS.filter((s) => s.group === group);

/** The keys of one shortcut ("Ctrl+K"), or "" for an id the document doesn't have. */
export const shortcutKeys = (id: string): string => shortcutById(id)?.keys ?? "";

/** "Save · Ctrl+S" for a button's tooltip (rule 5). */
export const withShortcut = (label: string, id: string): string => {
  const keys = shortcutKeys(id);
  return keys ? `${label} · ${keys}` : label;
};

/** One entry can list alternatives: "Alt+← / Alt+→" is two combos. */
export const combosOf = (keys: string): string[] => keys.split(" / ").map((k) => k.trim()).filter(Boolean);

/** "G H" and "N S": a letter, then a letter within a second. */
export const isSequence = (keys: string): boolean => /^[GN] \S$/.test(keys);

const KEY_NAMES: Record<string, string> = { "←": "ArrowLeft", "→": "ArrowRight", "↑": "ArrowUp", "↓": "ArrowDown", Esc: "Escape", Del: "Delete", Space: " " };

/** Does this key event press this single combo ("Ctrl+Alt+B", "F1", "Alt+←")? Ctrl also accepts Cmd on a Mac. */
export function matchesCombo(e: Pick<KeyboardEvent, "key" | "ctrlKey" | "metaKey" | "altKey" | "shiftKey">, combo: string): boolean {
  const parts = combo.split("+");
  // "Ctrl+=" and "Ctrl++" end in the key itself.
  const last = parts.pop() ?? "";
  const key = KEY_NAMES[last] ?? last;
  const mods = new Set(parts.map((p) => p.toLowerCase()));
  const ctrl = e.ctrlKey || e.metaKey;
  if (mods.has("ctrl") !== ctrl || mods.has("alt") !== e.altKey || mods.has("shift") !== e.shiftKey) return false;
  return e.key.length === 1 ? e.key.toLowerCase() === key.toLowerCase() : e.key === key;
}
