"use client";

import { useRouter } from "next/navigation";
import { useEffect, useMemo, useState } from "react";
import { toast } from "sonner";
import type { NavGroup } from "@/config/nav";
import { useLogout } from "@/features/auth/queries";
import { desktopMenu, type DesktopMenuData } from "@/features/desktop/menu";
import { OfflineBackupDialog } from "@/features/desktop/OfflineBackupDialog";
import { runShortcut } from "@/hooks/useGoToShortcuts";
import { useTheme } from "@/hooks/useTheme";
import { WIDE, useMediaQuery } from "@/hooks/useMediaQuery";
import { setBranchPickerOpen } from "@/stores/branchPicker";
import { commandPaletteStore } from "@/stores/commandPalette";
import { shortcutSheetStore } from "@/stores/shortcutSheet";
import { sidebarStore } from "@/stores/sidebar";

type MenuBridge = {
  menu?: { set: (data: DesktopMenuData | null) => void };
  onCommand?: (handler: (command: string) => void) => () => void;
};

const bridge = () => (typeof window === "undefined" ? undefined : (window as unknown as { meno?: MenuBridge }).meno);

/**
 * Inside the Electron shell: keeps the native menu bar in step with the signed-in person's menu (branch, edition and
 * role changes redraw it) and answers its commands. In a browser this does nothing.
 */
export function DesktopMenuSync({ menu, has }: { menu: NavGroup[]; has: (permission: string) => boolean }) {
  const router = useRouter();
  const wide = useMediaQuery(WIDE);
  const { toggle } = useTheme();
  const logout = useLogout();
  const [backup, setBackup] = useState(false);
  const data = useMemo(() => desktopMenu(menu, has), [menu, has]);

  useEffect(() => {
    bridge()?.menu?.set(data);
  }, [data]);
  // Signed out (the shell unmounts): back to the menu that names no screen.
  useEffect(() => () => bridge()?.menu?.set(null), []);

  const signOut = logout.mutate;
  useEffect(
    () =>
      bridge()?.onCommand?.((command) => {
        if (command.startsWith("shortcut:")) {
          if (!runShortcut(command.slice("shortcut:".length))) toast("This screen has nothing for that.", { id: "menu" });
        } else if (command === "command-search") commandPaletteStore.open();
        else if (command === "shortcuts") shortcutSheetStore.toggle();
        else if (command === "sidebar") (wide ? sidebarStore.toggleExpanded() : sidebarStore.setDrawer(true));
        else if (command === "theme") toggle();
        else if (command === "switch-branch") setBranchPickerOpen(true);
        else if (command === "offline-backup") setBackup(true);
        else if (command === "find") document.querySelector<HTMLInputElement>('main input[type="search"]')?.focus();
        else if (command === "sign-out") signOut(undefined, { onSettled: () => router.replace("/login/") });
      }),
    [router, signOut, toggle, wide],
  );
  return <OfflineBackupDialog open={backup} onOpenChange={setBackup} />;
}
