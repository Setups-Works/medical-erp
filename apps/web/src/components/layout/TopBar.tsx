"use client";

import { Button, Icon, Kbd } from "@marunthagam/ui";
import type { NavItemSpec } from "@/config/nav";
import { shortcutKeys } from "@/config/shortcuts";
import { commandPaletteStore } from "@/stores/commandPalette";
import { sidebarStore, useSidebar } from "@/stores/sidebar";
import { ThemeButton } from "./ThemeButton";

/**
 * 56 px top bar (DESIGN_LANGUAGE §5, docs/design/mockups/dashboard-demo.html): breadcrumb from the menu, command search and
 * `status` (edition, notifications). On a phone it also has the menu button, the theme switch and the account menu, which
 * otherwise sit in the sidebar.
 */
export function TopBar({ here, status, account }: { here: NavItemSpec | null; status?: React.ReactNode; account?: React.ReactNode }) {
  const { drawer } = useSidebar();
  const keys = shortcutKeys("global.command-search-any");

  return (
    <header className="sticky top-0 z-20 flex h-14 shrink-0 items-center gap-2 border-b border-line bg-paper px-3 md:px-7">
      <Button variant="ghost" size="icon" onClick={() => sidebarStore.setDrawer(!drawer)} aria-label={drawer ? "Hide menu" : "Show menu"} aria-expanded={drawer} data-testid="menu-button" className="md:hidden">
        <Icon name="menu" />
      </Button>
      {here && (
        <nav aria-label="Breadcrumb" className="min-w-0 flex-1">
          <ol className="flex items-center gap-1.5 text-[13px] whitespace-nowrap text-ink-4">
            {[here.group, here.section].filter(Boolean).map((part) => (
              <li key={part} className="hidden items-center gap-1.5 sm:flex">
                {part}
                <Icon name="chevron-right" className="size-3" />
              </li>
            ))}
            <li aria-current="page" className="truncate font-medium text-ink">
              {here.label}
            </li>
          </ol>
        </nav>
      )}
      <div className="ml-auto flex items-center gap-1">
        <Button
          variant="outline"
          onClick={commandPaletteStore.open}
          aria-label="Search"
          className="h-8 px-2 font-normal text-ink-4 lg:w-[280px] lg:justify-start lg:gap-2 lg:px-2.5"
          data-testid="search-button"
        >
          <Icon name="search" />
          <span className="hidden truncate lg:inline">Search medicine, bill, party…</span>
          {keys && <Kbd className="ml-auto hidden text-ink-4 shadow-none lg:inline-flex">{keys}</Kbd>}
        </Button>
        {status}
        {account && (
          <>
            <ThemeButton />
            {account}
          </>
        )}
      </div>
    </header>
  );
}
