"use client";

import { useContext, useEffect, useRef } from "react";
import { Button, Icon, Kbd, Menu, MenuContent, MenuItem, MenuTrigger, cn } from "@marunthagam/ui";
import { canOpen, locate } from "@/config/nav";
import { combosOf, shortcutKeys, withShortcut } from "@/config/shortcuts";
import { useNavItems } from "@/features/edition/queries";
import { usePermissions } from "@/hooks/usePermissions";
import { TAB_KINDS, tabTitle, type WorkTab } from "../model";
import { WorkTabsContext } from "./WorkTabs";

const tool = "inline-flex size-7 shrink-0 items-center justify-center rounded-tab p-0 text-ink-3 hover:bg-hover hover:text-ink focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring pointer-coarse:size-9";

/** The open bills, orders and invoices, under the top bar. */
export function WorkTabStrip() {
  const { tabs, activeId, open } = useContext(WorkTabsContext)!;
  const { has } = usePermissions();
  const items = useNavItems();
  const chosen = useRef<string | null>(null);
  if (tabs.length === 0) return null;
  const kinds = TAB_KINDS.filter((k) => {
    const page = k.create && has(k.create) ? locate(k.path, items) : null;
    return page !== null && canOpen(page, has);
  });
  const here = tabs.find((t) => t.id === activeId)?.kind ?? kinds[0];
  const keys = combosOf(shortcutKeys("global.switch-to-open"));
  return (
    <div className="sticky top-14 z-10 flex h-10 shrink-0 items-center gap-1 border-b border-line bg-paper px-2 md:px-4 print:hidden" data-testid="work-tabs">
      <nav aria-label="Open tabs" className="min-w-0 overflow-x-auto [scrollbar-width:none]">
        <ul className="flex items-center gap-1">
          {tabs.map((t, i) => <Tab key={t.id} tab={t} active={t.id === activeId} keys={i < 8 ? keys[i] : undefined} />)}
        </ul>
      </nav>
      {here && (
        <Button type="button" variant="ghost" size="icon" className={tool} onClick={() => open(here.add ?? here.path)} aria-label={`New tab: ${here.label}`} title={withShortcut(`New ${here.label.toLowerCase()}`, "global.new-tab-of")} data-testid="work-tab-add">
          <Icon name="plus" className="size-4" />
        </Button>
      )}
      {kinds.length > 1 && (
        <Menu>
          <MenuTrigger className={tool} aria-label="New tab of another kind" data-testid="work-tab-menu"><Icon name="chevron-down" className="size-3.5" /></MenuTrigger>
          <MenuContent
            align="start"
            // Opened once the menu is gone: it would take the cursor from the new screen's first field.
            onCloseAutoFocus={(e) => {
              if (!chosen.current) return;
              e.preventDefault();
              open(chosen.current);
              chosen.current = null;
            }}
          >
            {kinds.map((k) => <MenuItem key={k.path} onSelect={() => { chosen.current = k.path; }}><Icon name={k.icon} className="size-4 text-ink-3" />{k.label}</MenuItem>)}
          </MenuContent>
        </Menu>
      )}
    </div>
  );
}

function Tab({ tab, active, keys }: { tab: WorkTab; active: boolean; keys?: string }) {
  const { activate, close } = useContext(WorkTabsContext)!;
  const title = tabTitle(tab);
  const ref = useRef<HTMLLIElement>(null);
  useEffect(() => {
    if (active) ref.current?.scrollIntoView({ block: "nearest", inline: "nearest" });
  }, [active]);
  return (
    <li
      ref={ref}
      className={cn("flex h-7 max-w-56 shrink-0 items-center rounded-tab text-[12.5px] pointer-coarse:h-9", active ? "bg-raised font-medium text-ink shadow-[inset_0_0_0_1px_var(--line)]" : "text-ink-3 hover:bg-hover hover:text-ink")}
      // The middle button closes, as in a browser.
      onMouseDown={(e) => e.button === 1 && e.preventDefault()}
      onAuxClick={(e) => e.button === 1 && close(tab.id)}
      data-testid="work-tab"
    >
      <Button type="button" variant="ghost" onClick={() => activate(tab.id)} aria-current={active ? "page" : undefined} title={title} className={cn("h-full min-w-0 shrink gap-1.5 rounded-tab pr-0 pl-2.5 text-[12.5px] hover:bg-transparent", active ? "font-medium text-ink" : "font-normal text-ink-3 hover:text-ink")}>
        <Icon name={tab.kind.icon} className="size-3.5 shrink-0" />
        <span className="truncate">{title}</span>
        {tab.dirty && <span className="size-1.5 shrink-0 rounded-full bg-ink-3" role="img" aria-label="Not saved" />}
        {keys && <Kbd className="hidden shrink-0 shadow-none lg:inline-flex">{keys}</Kbd>}
      </Button>
      <Button type="button" variant="ghost" onClick={() => close(tab.id)} aria-label={`Close ${title}`} title={active ? withShortcut("Close tab", "global.close-this-tab") : "Close tab"} className="mx-1 size-5 shrink-0 rounded-tab p-0 text-ink-4 hover:text-ink pointer-coarse:size-8" data-testid="work-tab-close">
        <Icon name="x" className="size-3" />
      </Button>
    </li>
  );
}
