import type { Tint } from "@meno/ui";
import type { ShortcutSpec } from "@/config/shortcuts";

/** Registry ids the app shell answers today (useGlobalShortcuts). The rest of the document arrives with its screens. */
export const WIRED_GLOBAL = ["global.command-search-any", "global.shortcut-sheet-for", "global.show-hide-sidebar", "global.back-forward", "global.light-dark-theme"] as const;

/** Grid keys wired on transaction screens (useGridShortcuts): purchase orders, goods received, stock adjustments, purchase invoice entry. */
export const WIRED_GRID = ["grid.item-search-barcode", "grid.party-supplier-customer", "grid.batch-picker-for", "grid.save-post-confirm", "grid.new-line", "grid.remove-line", "grid.move-between-cells"] as const;

/** What a person can rely on today, in words (never colour alone). */
export function shortcutState(s: ShortcutSpec): { label: string; tint: Tint } {
  if (s.group === "desktop") return { label: "Desktop app", tint: "slate" };
  if (s.group === "goto" || s.group === "create") return s.live ? { label: "Works now", tint: "green" } : { label: "With its screen", tint: "slate" };
  if (s.group === "global") return (WIRED_GLOBAL as readonly string[]).includes(s.id) ? { label: "Works now", tint: "green" } : { label: "Coming", tint: "slate" };
  if (s.group === "grid" && (WIRED_GRID as readonly string[]).includes(s.id)) return { label: "Works on transaction screens", tint: "green" };
  return { label: "On its screen", tint: "blue" };
}
