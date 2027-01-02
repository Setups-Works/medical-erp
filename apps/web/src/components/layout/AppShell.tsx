"use client";

import { LockScreen } from "@/features/counterPin/components/LockScreen";
import { useApplyMyShortcuts } from "@/features/shortcuts/queries";
import { usePathname } from "next/navigation";
import { useMemo } from "react";
import { NAV_ITEMS } from "@/config/nav.generated";
import { buildMenu, locate, type NavGroup, type NavItemSpec } from "@/config/nav";
import { useCompanyEdition, useMyEdition } from "@/features/edition/queries";
import { CommandPalette } from "@/features/search/components/CommandPalette";
import { PracticeBar } from "@/features/practice/components/PracticeBar";
import { ShortcutSheet } from "@/features/shortcuts/components/ShortcutSheet";
import { useGlobalShortcuts } from "@/hooks/useGlobalShortcuts";
import { useGoToShortcuts } from "@/hooks/useGoToShortcuts";
import { useKeyboardNavigation } from "@/hooks/useKeyboardNavigation";
import { usePermissions } from "@/hooks/usePermissions";
import { PHONE, useMediaQuery } from "@/hooks/useMediaQuery";
import { BranchPicker } from "./BranchPicker";
import { DesktopMenuSync } from "./DesktopMenuSync";
import { DeviceGuard } from "./DeviceGuard";
import { OfflineAgent } from "@/features/offline/OfflineAgent";
import { QuickBillAgent } from "@/features/quickBill/QuickBillAgent";
import { WorkTabsProvider } from "@/features/workTabs/components/WorkTabs";
import { WorkTabStrip } from "@/features/workTabs/components/WorkTabStrip";
import { StatusBanner } from "./StatusBanner";
import { SupportBanner } from "./SupportBanner";
import { Sidebar } from "./Sidebar";
import { TopBar } from "./TopBar";
import { TopBarStatus } from "./TopBarStatus";
import { UserMenu } from "./UserMenu";

/**
 * The frame: sidebar, top bar and page. Shared by the tenant app and the Marunthagam staff pages. The account menu sits at the
 * foot of the sidebar, and in the top bar on a phone, where the sidebar is hidden.
 */
export function ShellFrame({ menu, items, home, label, account, status, tabs, menuFailed, onRetryMenu, children }: { menu: NavGroup[]; menuFailed?: boolean; onRetryMenu?: () => void; items: readonly NavItemSpec[]; home: string; label: string; account: (row: boolean) => React.ReactNode; status?: React.ReactNode; tabs?: React.ReactNode; children: React.ReactNode }) {
  const active = locate(usePathname(), items);
  const phone = useMediaQuery(PHONE);
  useKeyboardNavigation();
  return (
    // A [data-full-bleed] page (POS billing) gets the whole width and, on a counter PC, exactly the window's height.
    <div className="flex min-h-dvh bg-paper lg:full-bleed:h-dvh">
      <a href="#main" className="sr-only focus:not-sr-only focus:absolute focus:top-2 focus:left-2 focus:z-50 focus:rounded-ctl focus:bg-raised focus:px-3 focus:py-2 focus:text-[13px] focus:shadow-pop">
        Skip to content
      </a>
      <Sidebar menu={menu} failed={menuFailed} onRetry={onRetryMenu} active={active} home={home} label={label} account={phone ? undefined : account} />
      <div className="flex min-h-0 min-w-0 flex-1 flex-col">
        <SupportBanner />
        <PracticeBar />
        <StatusBanner />
        <TopBar here={active} status={status} account={phone ? account(false) : undefined} />
        {tabs}
        <main id="main" tabIndex={-1} className="outline-none mx-auto w-full max-w-[1240px] flex-1 px-4 pt-[22px] pb-12 md:px-8 md:pt-9 md:pb-[72px] full-bleed:flex full-bleed:min-h-0 full-bleed:max-w-none full-bleed:flex-col full-bleed:p-0!">
          {children}
        </main>
      </div>
    </div>
  );
}

/** Frame for every signed-in workspace page (apps/web AGENTS.md: `(app)/layout.tsx`). */
export function AppShell({ children }: { children: React.ReactNode }) {
  useGoToShortcuts();
  useGlobalShortcuts();
  useApplyMyShortcuts();
  const permissions = usePermissions();
  const edition = useCompanyEdition();
  // Until the edition is known no page shows, the same as while permissions load: a retailer never sees wholesale pages flash by.
  // Without the permissions the menu would hold only the few pages everyone may open, and look as if the rest were gone.
  const waiting = useMyEdition().isPending || !permissions.isKnown;
  const menu = useMemo(() => (waiting ? [] : buildMenu(edition, permissions.has)), [waiting, edition, permissions]);
  return (
    <WorkTabsProvider>
    <ShellFrame menu={menu} menuFailed={permissions.isError && !permissions.isKnown} onRetryMenu={() => void permissions.refetch()} items={NAV_ITEMS} home="/dashboard/" label="Main" status={<TopBarStatus />} tabs={<WorkTabStrip />} account={(row) => <UserMenu row={row} />}>
      <DesktopMenuSync menu={menu} has={permissions.has} />
      {children}
      <DeviceGuard />
      <OfflineAgent />
      <QuickBillAgent />
      <LockScreen />
      <BranchPicker />
      <ShortcutSheet />
      <CommandPalette />
    </ShellFrame>
    </WorkTabsProvider>
  );
}
