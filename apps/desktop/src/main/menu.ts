import { app, BrowserWindow, Menu, shell, type MenuItemConstructorOptions } from "electron";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { checkForUpdatesNow } from "../updater";

type NavItem = { group: string; label: string; route: string; section?: string; shortcut?: string; live: boolean };

/** Reads dist/nav.json, generated from the web sidebar table by scripts/build.mjs (NAV-03). */
function loadNav(): NavItem[] {
  return JSON.parse(readFileSync(join(__dirname, "..", "nav.json"), "utf8")) as NavItem[];
}

/** Go menu: one submenu per sidebar group. Only screens that exist (`live`) are listed. */
export function goMenu(items: NavItem[], go: (route: string) => void): MenuItemConstructorOptions[] {
  const groups = new Map<string, NavItem[]>();
  for (const i of items) if (i.live) groups.set(i.group, [...(groups.get(i.group) ?? []), i]);
  const entry = (i: NavItem): MenuItemConstructorOptions => ({
    label: i.shortcut ? `${i.label}\t${i.shortcut}` : i.label,
    click: () => go(i.route),
  });
  const out: MenuItemConstructorOptions[] = [];
  for (const [group, list] of groups) {
    const sections = new Set(list.map((i) => i.section ?? ""));
    if (sections.size <= 1) {
      out.push(list.length === 1 && group === "Dashboard" ? entry(list[0]!) : { label: group, submenu: list.map(entry) });
      continue;
    }
    const submenu: MenuItemConstructorOptions[] = [];
    for (const s of sections) {
      if (submenu.length) submenu.push({ type: "separator" });
      if (s) submenu.push({ label: s, enabled: false });
      submenu.push(...list.filter((i) => (i.section ?? "") === s).map(entry));
    }
    out.push({ label: group, submenu });
  }
  return out;
}

export function installMenu(getWindow: () => BrowserWindow | null, go: (route: string) => void, isDev: boolean): void {
  const win = () => getWindow()?.webContents;
  const template: MenuItemConstructorOptions[] = [
    ...(process.platform === "darwin" ? [{ role: "appMenu" } as MenuItemConstructorOptions] : []),
    { label: "File", submenu: [{ role: process.platform === "darwin" ? "close" : "quit" }] },
    { role: "editMenu" },
    {
      label: "View",
      submenu: [
        { role: "reload" },
        { role: "resetZoom" },
        { role: "zoomIn" },
        { role: "zoomOut" },
        { type: "separator" },
        { role: "togglefullscreen" },
        ...(isDev ? ([{ role: "toggleDevTools" }] as MenuItemConstructorOptions[]) : []),
      ],
    },
    {
      label: "Go",
      submenu: [
        ...goMenu(loadNav(), go),
        { type: "separator" },
        { label: "Back", accelerator: "Alt+Left", click: () => win()?.navigationHistory.goBack() },
        { label: "Forward", accelerator: "Alt+Right", click: () => win()?.navigationHistory.goForward() },
      ],
    },
    { role: "windowMenu" },
    {
      label: "Help",
      submenu: [
        { label: "Check for updates…", click: () => checkForUpdatesNow() },
        { label: "Show log folder", click: () => void shell.openPath(app.getPath("logs")) },
      ],
    },
  ];
  Menu.setApplicationMenu(Menu.buildFromTemplate(template));
}
