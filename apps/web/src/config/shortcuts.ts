import { formatKeys, isMac } from "@marunthagam/ui/keys";
import { SHORTCUTS } from "./shortcuts.generated";

/**
 * The one shortcut registry (NAV-04, KEYBOARD_SHORTCUTS.md rule 1). Every shortcut, its keys and its words come from the
 * document through shortcuts.generated.ts (`pnpm gen:shortcuts`). Screens never test a key themselves: they call
 * `useShortcut(id, handler)` or show `shortcutLabel(id)`. Change a key by changing the document.
 */
export type ShortcutGroup = "global" | "goto" | "create" | "list" | "form" | "grid" | "desktop" | "tally";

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
  { group: "tally", label: "Tally keys", hint: "Desktop app: on lists, dashboards and reports. While you enter a document, its own keys count." },
];

export const ALL_SHORTCUTS: readonly ShortcutSpec[] = SHORTCUTS;

// ---------------------------------------------------------------- the keys this person changed (MKT-08)
let overrides: ReadonlyMap<string, string> = new Map();
const watchers = new Set<() => void>();

/** Replaces the person's own keys (from /api/v1/me/shortcuts). Everything below answers with them from then on. */
export function setShortcutOverrides(next: ReadonlyMap<string, string>) {
  overrides = next;
  watchers.forEach((w) => w());
}
export const shortcutOverrides = () => overrides;
export const watchShortcutOverrides = (w: () => void) => {
  watchers.add(w);
  return () => watchers.delete(w);
};

/** The spec as this person sees it: their own keys when they changed them, else the document's. */
const effective = (s: ShortcutSpec): ShortcutSpec => (overrides.has(s.id) ? { ...s, keys: overrides.get(s.id) as string } : s);

export const shortcutById = (id: string): ShortcutSpec | undefined => {
  const s = ALL_SHORTCUTS.find((x) => x.id === id);
  return s && effective(s);
};

export const shortcutsIn = (group: ShortcutGroup): ShortcutSpec[] => ALL_SHORTCUTS.filter((s) => s.group === group).map(effective);

/** A key can be changed when it is one plain combination: not a G / N sequence, not a pair of alternatives, not desktop-only. */
export const isChangeable = (s: ShortcutSpec): boolean => s.group !== "desktop" && s.group !== "tally" && !isSequence(s.keys) && !s.keys.includes(" / ") && !s.keys.includes(" ");

/** The document's keys, whatever this person changed. */
export const defaultKeys = (id: string): string => ALL_SHORTCUTS.find((s) => s.id === id)?.keys ?? "";

/** The keys of one shortcut ("Ctrl+K"), or "" for an id the document doesn't have. */
export const shortcutKeys = (id: string): string => shortcutById(id)?.keys ?? "";

/** "Save · Ctrl+S" for a button's tooltip (rule 5). */
export const withShortcut = (label: string, id: string): string => {
  const keys = shortcutKeys(id);
  return keys ? `${label} · ${formatKeys(keys, isMac())}` : label;
};

/** One entry can list alternatives: "Alt+← / Alt+→" is two combos. */
export const combosOf = (keys: string): string[] => keys.split(" / ").map((k) => k.trim()).filter(Boolean);

/** "G H" and "N S": a letter, then a letter within a second. */
export const isSequence = (keys: string): boolean => /^[GN] \S$/.test(keys);

const KEY_NAMES: Record<string, string> = { "←": "ArrowLeft", "→": "ArrowRight", "↑": "ArrowUp", "↓": "ArrowDown", Esc: "Escape", Del: "Delete", Space: " " };

/** Does this key event press this single combo ("Ctrl+Alt+B", "F1", "Alt+←")? Ctrl also accepts Cmd on a Mac. */
export function matchesCombo(e: Pick<KeyboardEvent, "key" | "ctrlKey" | "metaKey" | "altKey" | "shiftKey"> & { code?: string }, combo: string): boolean {
  const parts = combo.split("+");
  // "Ctrl+=" and "Ctrl++" end in the key itself.
  const last = parts.pop() ?? "";
  const key = KEY_NAMES[last] ?? last;
  const mods = new Set(parts.map((p) => p.toLowerCase()));
  const ctrl = e.ctrlKey || e.metaKey;
  if (mods.has("ctrl") !== ctrl || mods.has("alt") !== e.altKey || mods.has("shift") !== e.shiftKey) return false;
  // Option (Alt) on a Mac types another character ("©" for G), so the physical key decides.
  if (e.altKey && /^[A-Z]$/i.test(key) && e.code?.startsWith("Key")) return e.code === `Key${key.toUpperCase()}`;
  return e.key.length === 1 ? e.key.toLowerCase() === key.toLowerCase() : e.key === key;
}

const KEY_OF: Record<string, string> = { ArrowLeft: "←", ArrowRight: "→", ArrowUp: "↑", ArrowDown: "↓", Escape: "Esc", Delete: "Del", " ": "Space" };

/**
 * The combination a key event presses, written as the document writes it ("Ctrl+Alt+B", "F7"), or null when it can't be
 * a shortcut: a lone key, Shift without Ctrl or Alt, a modifier on its own. Mirrors the server's key shape.
 */
export function comboFromEvent(e: Pick<KeyboardEvent, "key" | "ctrlKey" | "metaKey" | "altKey" | "shiftKey">): string | null {
  const ctrl = e.ctrlKey || e.metaKey;
  if (["Control", "Alt", "Shift", "Meta"].includes(e.key)) return null;
  const isF = /^F([1-9]|1[0-2])$/.test(e.key);
  if (isF && !ctrl && !e.altKey && !e.shiftKey) return e.key;
  if (!ctrl && !e.altKey) return null;
  const key = KEY_OF[e.key] ?? (e.key.length === 1 ? e.key.toUpperCase() : e.key);
  if (!/^([A-Z0-9]|F([1-9]|1[0-2])|Esc|Del|Enter|Tab|Space|←|↑|→|↓|[-=,./;'\[\]\\])$/.test(key)) return null;
  return [ctrl ? "Ctrl" : "", e.altKey ? "Alt" : "", e.shiftKey ? "Shift" : "", key].filter(Boolean).join("+");
}

/** Keys the browser keeps for itself; a shortcut on them would never reach the page. */
const BROWSER_KEYS = ["Ctrl+W", "Ctrl+T", "Ctrl+N", "Ctrl+Tab", "Ctrl+R", "Ctrl+L", "Ctrl+Q", "Alt+F4", "Alt+Tab", "F11", "F12", "Ctrl+Shift+N", "Ctrl+Shift+T"];

/** Why `combo` can't go on shortcut `id`, in words, or null when it can. Every other shortcut counts, with the keys it has now. */
export function conflictFor(id: string, combo: string): string | null {
  const lower = combo.toLowerCase();
  if (BROWSER_KEYS.some((k) => k.toLowerCase() === lower)) return `${formatKeys(combo, isMac())} belongs to your browser.`;
  // The Tally keys give way to every other shortcut, so they are never in the way of one.
  const other = ALL_SHORTCUTS.filter((s) => s.group !== "tally").map((s) => effective(s)).find((s) => s.id !== id && combosOf(s.keys).some((k) => k.toLowerCase() === lower));
  return other ? `${formatKeys(combo, isMac())} is already used for “${other.action}”.` : null;
}

