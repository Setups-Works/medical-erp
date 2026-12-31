import { canOpen, type NavGroup, type NavItemSpec, locate } from "@/config/nav";
import { formatKeys, isMac } from "@marunthagam/ui/keys";
import { ALL_SHORTCUTS } from "@/config/shortcuts";

/**
 * What the desktop menu bar is built from (NAV-03): the same permission- and edition-filtered menu as the sidebar, plus
 * the "N" create actions this person may open. The Electron main process draws it and nobody keeps a second list.
 */

export type DesktopMenuEntry = { label: string; route: string; shortcut?: string };
export type DesktopMenuGroup = { label: string; sections: { name: string | null; items: DesktopMenuEntry[] }[] };
export type DesktopMenuData = { go: DesktopMenuGroup[]; create: DesktopMenuEntry[]; vouchers: DesktopMenuEntry[] };

const entry = (i: NavItemSpec): DesktopMenuEntry => ({ label: i.label, route: `${i.route}/`, shortcut: i.shortcut });

export function desktopMenu(groups: readonly NavGroup[], has: (permission: string) => boolean): DesktopMenuData {
  const go = groups
    .map((g) => ({ label: g.name, sections: g.sections.map((s) => ({ name: s.name, items: s.items.filter((i) => i.live).map(entry) })).filter((s) => s.items.length) }))
    .filter((g) => g.sections.length);
  // A create action is offered only when the menu item that owns its page is in this person's menu.
  const shown = new Set(groups.flatMap((g) => g.sections.flatMap((s) => s.items.map((i) => i.route))));
  const offered = (group: "create" | "tally") =>
    ALL_SHORTCUTS.filter((s) => s.group === group && s.live && s.route).filter((s) => {
      const owner = locate(s.route!);
      return owner !== null && shown.has(owner.route) && canOpen(owner, has);
    });
  const create = offered("create")
    .map((s) => ({ label: s.action.replace(/^New /, ""), route: `${s.route}/`, shortcut: s.keys }));
  // The keys are only shown: the page answers them, and not while something is being entered (useGoToShortcuts).
  const vouchers = offered("tally").map((s) => ({ label: s.action, route: `${s.route}/`, shortcut: formatKeys(s.keys, isMac()) }));
  return { go, create, vouchers };
}
