"use client";

import { WIDE, useMediaQuery } from "./useMediaQuery";
import { useRouter } from "next/navigation";
import { setBranchPickerOpen } from "@/stores/branchPicker";
import { useShortcut } from "./useGoToShortcuts";
import { useTheme } from "./useTheme";
import { commandPaletteStore } from "@/stores/commandPalette";
import { shortcutSheetStore } from "@/stores/shortcutSheet";
import { sidebarStore } from "@/stores/sidebar";

/**
 * The global keys the shell can answer today (KEYBOARD_SHORTCUTS.md "Global"): the shortcut sheet, sidebar, theme and
 * back / forward. Command search is answered here too (NAV-02). Screen lock joins with the counter PIN. Ids are the registry's
 * (config/shortcuts.generated.ts); the keys are the document's.
 */
export function useGlobalShortcuts() {
  const wide = useMediaQuery(WIDE);
  const { toggle } = useTheme();
  const router = useRouter();
  useShortcut("global.switch-branch", () => setBranchPickerOpen(true));
  useShortcut("global.help-for-the", () => router.push("/help/"));
  useShortcut("global.command-search-any", () => commandPaletteStore.toggle());
  useShortcut("global.shortcut-sheet-for", () => shortcutSheetStore.toggle());
  useShortcut("global.show-hide-sidebar", () => (wide ? sidebarStore.toggleExpanded() : sidebarStore.setDrawer(true)));
  useShortcut("global.light-dark-theme", toggle);
  useShortcut("global.back-forward", (combo) => (combo.endsWith("←") ? window.history.back() : window.history.forward()));
}
