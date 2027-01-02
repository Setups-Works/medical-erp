"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { Button, Icon, Kbd, Wordmark, cn } from "@marunthagam/ui";
import type { NavGroup, NavItemSpec } from "@/config/nav";
import { WIDE, useMediaQuery } from "@/hooks/useMediaQuery";
import { withShortcut } from "@/config/shortcuts";
import { ThemeButton } from "./ThemeButton";
import { sidebarStore, useSidebar } from "@/stores/sidebar";

/**
 * App sidebar (NAV-01, NAVIGATION.md, DESIGN_LANGUAGE §5). A 56 px icon rail that opens to a 256 px panel: at 1280 px
 * and wider the panel pushes the page and the choice is remembered; narrower, it covers the page and closes after
 * a click; under 768 px the rail is hidden and the panel opens from the top bar's menu button.
 * Look: docs/design/mockups/dashboard-demo.html (wordmark and collapse button, groups, account at the foot).
 * The shell passes the menu: the tenant app (NAVIGATION.md sidebar) or Marunthagam staff (NAVIGATION.md platform sidebar).
 */
export function Sidebar({ menu, failed = false, onRetry, active, home, label, account }: { menu: NavGroup[]; /** The menu could not be loaded. */ failed?: boolean; onRetry?: () => void; active: NavItemSpec | null; home: string; label: string; account?: (row: boolean) => React.ReactNode }) {
  const pathname = usePathname();
  const { expanded, openGroups, drawer } = useSidebar();
  const wide = useMediaQuery(WIDE);
  const open = drawer || (wide && expanded);
  // Rail only: pointing at a group's icon shows its pages in a fly-out beside it (the dashboard demo's behaviour,
  // docs/design/mockups/dashboard-demo.html). It follows the pointer from icon to icon and closes 250 ms after the pointer leaves.
  const [fly, setFly] = useState<{ name: string; top: number } | null>(null);
  const flyTimer = useRef<ReturnType<typeof setTimeout> | undefined>(undefined);
  const showFly = (name: string, top: number) => {
    clearTimeout(flyTimer.current);
    setFly({ name, top: Math.max(8, Math.min(top, window.innerHeight - 320)) });
  };
  const hideFly = () => {
    clearTimeout(flyTimer.current);
    flyTimer.current = setTimeout(() => setFly(null), 250);
  };
  useEffect(() => () => clearTimeout(flyTimer.current), []);

  // Going to a page in another group opens that group and folds the others.
  const activeGroup = active?.group;
  // First load keeps what the person left open (plus this page's group); a later move to another group folds the rest.
  const lastGroup = useRef<string | undefined>(undefined);
  useEffect(() => {
    if (activeGroup) {
      if (lastGroup.current === undefined) sidebarStore.ensureOpen(activeGroup);
      else if (activeGroup !== lastGroup.current) sidebarStore.openOnly(activeGroup);
    }
    lastGroup.current = activeGroup;
  }, [activeGroup]);

  // Leaving a page closes the covering panel and folds the wide panel to the rail (not on the first load, so a reload keeps
  // what the person had open); Esc closes the panel too (KEYBOARD_SHORTCUTS.md rule 8).
  const lastPath = useRef(pathname);
  useEffect(() => {
    sidebarStore.setDrawer(false);
    if (lastPath.current !== pathname) {
      sidebarStore.collapse();
      setFly(null);
    }
    lastPath.current = pathname;
  }, [pathname]);
  useEffect(() => {
    if (!fly) return;
    const onKey = (e: KeyboardEvent) => e.key === "Escape" && setFly(null);
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [fly]);
  useEffect(() => {
    if (!drawer) return;
    const onKey = (e: KeyboardEvent) => e.key === "Escape" && sidebarStore.setDrawer(false);
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [drawer]);

  const reveal = (group: string) => {
    if (wide) sidebarStore.reveal(group);
    else {
      sidebarStore.openOnly(group);
      sidebarStore.setDrawer(true);
    }
  };

  return (
    <>
      {/* Keeps the page clear of the fixed sidebar: the rail on tablets, the rail or panel on counter PCs. */}
      <div aria-hidden className={cn("hidden shrink-0 md:block md:w-14", expanded && "xl:w-64")} />
      {drawer && !wide && <div aria-hidden className="fixed inset-0 z-30 bg-ink/20" onClick={() => sidebarStore.setDrawer(false)} />}
      <aside
        aria-label="Main menu"
        data-testid="sidebar"
        data-state={open ? "open" : "rail"}
        className={cn(
          "fixed inset-y-0 left-0 z-40 flex flex-col border-r border-line bg-side transition-[width] duration-200 ease-meno-out motion-reduce:transition-none",
          open ? "w-64" : "hidden w-14 md:flex",
        )}
      >
        <div className={cn("flex h-14 shrink-0 items-center", open ? "justify-between pr-2.5 pl-[18px]" : "justify-center")}>
          {(open || !wide) && (
            <Link href={home} aria-label={label === "Main" ? "Marunthagam home" : `Marunthagam ${label.toLowerCase()} home`} className="flex items-baseline gap-1.5 rounded-tab">
              {open ? <Wordmark size={26} /> : <span className="font-brand text-[26px] leading-none text-ink">M</span>}
              {open && <span className="text-[11px] font-medium text-ink-4">{label === "Main" ? "Pharmacy ERP" : label}</span>}
            </Link>
          )}
          {wide && (
            <Button
              variant="ghost"
              size="icon"
              className="text-ink-4"
              onClick={sidebarStore.toggleExpanded}
              aria-label={open ? "Collapse sidebar" : "Expand sidebar"}
              title={withShortcut(open ? "Collapse sidebar" : "Expand sidebar", "global.show-hide-sidebar")}
              aria-expanded={open}
              data-testid="sidebar-toggle"
            >
              <Icon name="panel-left" />
            </Button>
          )}
          {drawer && !wide && (
            <Button variant="ghost" size="icon" onClick={() => sidebarStore.setDrawer(false)} aria-label="Close menu">
              <Icon name="x" />
            </Button>
          )}
        </div>
        <nav aria-label="Main" className="flex-1 overflow-y-auto overscroll-contain px-2.5 pb-4 [scrollbar-width:thin]">
          {failed && (
            <div role="status" data-testid="menu-failed" className={cn("py-2", open ? "px-2" : "flex justify-center")}>
              {open && <p className="mb-2 text-[13px] text-ink-3">Couldn’t load your menu.</p>}
              <Button variant={open ? "outline" : "ghost"} size={open ? "sm" : "icon"} onClick={onRetry} aria-label="Load the menu again" title="Couldn’t load your menu. Try again">
                {open ? "Try again" : <Icon name="refresh" />}
              </Button>
            </div>
          )}
          {menu.map((g) =>
            open ? <Group key={g.name} group={g} isOpen={openGroups.includes(g.name)} active={active} /> : <RailButton key={g.name} group={g} active={active} onClick={() => reveal(g.name)} onHover={(top) => wide && showFly(g.name, top)} onLeave={hideFly} />,
          )}
        </nav>

        {account && (
          <div className={cn("flex shrink-0 items-center gap-1 border-t border-line p-2.5", !open && "flex-col")}>
            {account(open)}
            <ThemeButton />
          </div>
        )}
      </aside>
      {fly && !open && wide && (
        <FlyOut group={menu.find((g) => g.name === fly.name)} top={fly.top} active={active} onEnter={() => clearTimeout(flyTimer.current)} onLeave={hideFly} />
      )}
    </>
  );
}

function RailButton({ group, active, onClick, onHover, onLeave }: { group: NavGroup; active: NavItemSpec | null; onClick: () => void; onHover: (top: number) => void; onLeave: () => void }) {
  const current = active?.group === group.name;
  return (
    <div className="flex justify-center py-0.5">
      <button
        type="button"
        onClick={onClick}
        onMouseEnter={(e) => onHover(e.currentTarget.getBoundingClientRect().top)}
        onMouseLeave={onLeave}
        onFocus={(e) => onHover(e.currentTarget.getBoundingClientRect().top)}
        aria-label={group.name}
        className={cn("grid size-9 place-items-center rounded-tab text-ink-4 hover:bg-hover hover:text-ink", current && "bg-raised text-ink-2 shadow-[0_0_0_1px_var(--line)]")}
      >
        <Icon name={group.icon} />
      </button>
    </div>
  );
}

function Group({ group, isOpen, active }: { group: NavGroup; isOpen: boolean; active: NavItemSpec | null }) {
  const id = `nav-${group.name.toLowerCase().replace(/[^a-z]+/g, "-")}`;
  const holdsActive = active?.group === group.name;
  return (
    <div className="mt-px">
      <button
        type="button"
        aria-expanded={isOpen}
        aria-controls={id}
        onClick={() => sidebarStore.toggleGroup(group.name)}
        className={cn("group/nav flex h-8 w-full items-center gap-2.5 rounded-tab px-2 text-[13.5px] hover:bg-hover hover:text-ink pointer-coarse:h-10", holdsActive ? "font-medium text-ink" : "text-ink-2")}
      >
        <Icon name={group.icon} className={holdsActive ? "text-ink-2" : "text-ink-4"} />
        <span className="flex-1 text-left">{group.name}</span>
        <Icon name="chevron-right" className={cn("size-[13px] text-ink-4 transition-[rotate,opacity] duration-200 ease-meno motion-reduce:transition-none", isOpen ? "rotate-90" : "opacity-0 group-hover/nav:opacity-100 group-focus-visible/nav:opacity-100")} />
      </button>
      {/* Always mounted so the height can animate (grid 0fr -> 1fr); `inert` keeps closed links out of the tab order. */}
      <div className={cn("grid transition-[grid-template-rows] duration-200 ease-meno-out motion-reduce:transition-none", isOpen ? "grid-rows-[1fr]" : "grid-rows-[0fr]")}>
        <ul id={id} inert={!isOpen} className={cn("ml-4 flex min-h-0 flex-col gap-px overflow-hidden border-l border-line-2 pl-2.5 transition-[visibility] duration-200 motion-reduce:transition-none", !isOpen && "invisible")}>
          {group.sections.map((s) => (
            <li key={s.name ?? "_"}>
              {s.name && <p className="px-2 pt-2.5 pb-1 text-[11px] font-medium text-ink-4">{s.name}</p>}
              <ul className="flex flex-col gap-px">
                {s.items.map((item) => (
                  <li key={item.route}>
                    <Item item={item} current={active?.route === item.route} />
                  </li>
                ))}
              </ul>
            </li>
          ))}
        </ul>
      </div>
    </div>
  );
}

function Item({ item, current, flat }: { item: NavItemSpec; current: boolean; flat?: boolean }) {
  const base = cn("relative flex h-[29px] items-center gap-2 rounded-tab px-2 text-[13px] pointer-coarse:h-10");
  if (!item.live) {
    return (
      <span aria-disabled="true" className={cn(base, "text-ink-4")}>
        <span className="flex-1 truncate">{item.label}</span>
        <span className="text-[11px]">Soon</span>
      </span>
    );
  }
  return (
    <Link href={`${item.route}/`} aria-current={current ? "page" : undefined} className={cn(base, "text-ink-3 hover:bg-hover hover:text-ink", current && "bg-raised font-medium text-ink shadow-[inset_0_0_0_1px_var(--line)]")}>
      {current && !flat && <span aria-hidden className="absolute inset-y-2 -left-2.5 w-[1.5px] bg-accent" />}
      <span className="truncate">{item.label}</span>
      {item.edition === "W" && (
        <span aria-hidden title="Wholesale edition only" className="rounded-xs px-[3px] font-mono text-[11px] leading-[14px] text-ink-4 shadow-[inset_0_0_0_1px_var(--line-2)]">
          W
        </span>
      )}
      {item.shortcut && <Kbd className="ml-auto hidden text-ink-4 shadow-none xl:inline-flex">{item.shortcut}</Kbd>}
    </Link>
  );
}

/** The pages of one group, floating beside the rail (fixed, so the rail's scroll area can't clip it). */
function FlyOut({ group, top, active, onEnter, onLeave }: { group: NavGroup | undefined; top: number; active: NavItemSpec | null; onEnter: () => void; onLeave: () => void }) {
  if (!group) return null;
  return (
    <div
      role="group"
      aria-label={`${group.name} pages`}
      data-testid="sidebar-flyout"
      style={{ top, maxHeight: `calc(100dvh - ${top}px - 8px)` }}
      onMouseEnter={onEnter}
      onMouseLeave={onLeave}
      className="fixed left-[60px] z-40 min-w-[230px] overscroll-contain overflow-y-auto rounded-tile bg-raised p-1.5 shadow-pop"
    >
      <p className="px-2 pt-1 pb-1 text-[12px] font-medium text-ink-4">{group.name}</p>
      {group.sections.map((s) => (
        <div key={s.name ?? "_"}>
          {s.name && <p className="px-2 pt-2 pb-1 text-[11.5px] text-ink-4">{s.name}</p>}
          <ul className="flex flex-col gap-px">
            {s.items.map((item) => (
              <li key={item.route}>
                <Item item={item} current={active?.route === item.route} flat />
              </li>
            ))}
          </ul>
        </div>
      ))}
    </div>
  );
}
