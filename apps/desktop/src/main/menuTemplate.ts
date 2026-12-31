import type { MenuItemConstructorOptions } from "electron";

/**
 * The native menu bar (NAV-03, NAVIGATION.md "Desktop menu bar") as plain data, so it is testable without Electron.
 * Go and New come from the signed-in person's menu, sent by the web app; nothing about screens is listed by hand here.
 */

export type MenuEntry = { label: string; route: string; shortcut?: string };
export type MenuData = { go: { label: string; sections: { name: string | null; items: MenuEntry[] }[] }[]; create: MenuEntry[]; vouchers: MenuEntry[] };

export type MenuActions = {
  go: (route: string) => void;
  command: (command: string) => void;
  back: () => void;
  forward: () => void;
  newWindow: () => void;
  /** 1: the next open window, -1: the one before. */
  otherWindow: (by: 1 | -1) => void;
  checkForUpdates: () => void;
  showLogs: () => void;
  print: () => void;
  savePdf: () => void;
  lightGraphics: (on: boolean) => void;
};

const MAX_ITEMS = 100;

const text = (v: unknown): v is string => typeof v === "string" && v.length > 0 && v.length <= 80;
/** An app path, never another origin. */
const path = (v: unknown): v is string => typeof v === "string" && /^\/(?!\/)[A-Za-z0-9/_\-?=&.]{0,200}$/.test(v);
const list = (v: unknown): unknown[] => (Array.isArray(v) ? v.slice(0, MAX_ITEMS) : []);
const object = (v: unknown): Record<string, unknown> => (v && typeof v === "object" ? (v as Record<string, unknown>) : {});

function entries(v: unknown): MenuEntry[] {
  return list(v)
    .map(object)
    .filter((e) => text(e.label) && path(e.route))
    .map((e) => ({ label: e.label as string, route: e.route as string, shortcut: text(e.shortcut) ? e.shortcut : undefined }));
}

/** The renderer is not trusted: anything that isn't the expected shape is dropped. */
export function parseMenuData(raw: unknown): MenuData | null {
  if (!raw || typeof raw !== "object") return null;
  const data = raw as Record<string, unknown>;
  const go = list(data.go)
    .map(object)
    .filter((g) => text(g.label))
    .map((g) => ({
      label: g.label as string,
      sections: list(g.sections)
        .map(object)
        .map((s) => ({ name: text(s.name) ? s.name : null, items: entries(s.items) }))
        .filter((s) => s.items.length),
    }))
    .filter((g) => g.sections.length);
  return { go, create: entries(data.create), vouchers: entries(data.vouchers) };
}

export function buildTemplate(data: MenuData | null, actions: MenuActions, opts: { mac: boolean; isDev: boolean; lightGraphics?: boolean }): MenuItemConstructorOptions[] {
  const open = (e: MenuEntry): MenuItemConstructorOptions => ({ label: e.shortcut ? `${e.label}\t${e.shortcut}` : e.label, click: () => actions.go(e.route) });
  const cmd = (label: string, command: string, accelerator?: string): MenuItemConstructorOptions => ({ label, accelerator, click: () => actions.command(command) });
  // Answered by the page itself (the key works there, under its rules), so the key is only shown: on a Mac an accelerator would
  // fire as well.
  const keyed = (label: string, shortcut: string, keys: string): MenuItemConstructorOptions =>
    cmd(`${label}\t${opts.mac ? keys.replace("Ctrl+", "\u2318").replace("Alt+", "\u2325") : keys}`, `shortcut:${shortcut}`);
  const separator: MenuItemConstructorOptions = { type: "separator" };
  const signedIn = data !== null;

  const goGroups = (data?.go ?? []).map((group): MenuItemConstructorOptions => {
    const items = group.sections.flatMap((s) => s.items);
    if (group.label === "Dashboard" && items.length === 1) return open(items[0]!);
    const submenu: MenuItemConstructorOptions[] = [];
    for (const s of group.sections) {
      if (submenu.length) submenu.push(separator);
      if (s.name) submenu.push({ label: s.name, enabled: false });
      submenu.push(...s.items.map(open));
    }
    return { label: group.label, submenu };
  });
  const routes = new Set((data?.go ?? []).flatMap((g) => g.sections.flatMap((s) => s.items.map((i) => i.route))));
  const page = (label: string, route: string): MenuItemConstructorOptions[] => (routes.has(route) ? [{ label, click: () => actions.go(route) }] : []);

  const file: MenuItemConstructorOptions[] = [
    ...(signedIn
      ? [cmd("Switch branch…", "switch-branch", "Ctrl+Alt+B"), ...page("Switch company…", "/admin/firms/"), ...page("Printer profiles…", "/admin/printing/"), separator]
      : []),
    ...(signedIn ? [keyed("Save", "form.save-draft", "Ctrl+S"), keyed("Export this list…", "list.export-the-current", "Ctrl+E")] : []),
    { label: "Print this page…", accelerator: "CmdOrCtrl+P", click: actions.print },
    { label: "Save page as PDF…", click: actions.savePdf },
    separator,
    ...(signedIn ? [cmd("Export offline backup…", "offline-backup"), separator, keyed("Lock screen", "global.lock-screen-pin", "Ctrl+Alt+L"), cmd("Sign out", "sign-out"), separator] : []),
    { role: opts.mac ? "close" : "quit" },
  ];

  const view: MenuItemConstructorOptions[] = [
    ...(signedIn ? [cmd("Command search", "command-search", "CmdOrCtrl+K"), cmd("Show / hide sidebar", "sidebar", "CmdOrCtrl+B"), cmd("Light / Dark", "theme", "Ctrl+Alt+T"), separator] : []),
    { role: "reload" },
    { role: "resetZoom" },
    { role: "zoomIn" },
    { role: "zoomOut" },
    separator,
    { role: "togglefullscreen" },
    // For old counter PCs with weak or faulty graphics drivers; it takes effect at the next start.
    { label: "Light graphics (older computers)", type: "checkbox", checked: opts.lightGraphics === true, click: (item) => actions.lightGraphics(item.checked) },
    ...(opts.isDev ? ([{ role: "toggleDevTools" }] as MenuItemConstructorOptions[]) : []),
  ];

  const edit: MenuItemConstructorOptions[] = [
    { role: "undo" },
    { role: "redo" },
    separator,
    { role: "cut" },
    { role: "copy" },
    { role: "paste" },
    { role: "pasteAndMatchStyle", label: "Paste as plain text" },
    { role: "delete" },
    { role: "selectAll" },
    ...(signedIn ? [separator, cmd("Find", "find", "CmdOrCtrl+F")] : []),
  ];

  const tools: MenuItemConstructorOptions[] = [
    keyed("Sync now", "desktop.sync-now-dsk", "Ctrl+Alt+S"),
    keyed("Sync issues…", "desktop.open-sync-issues", "Ctrl+Alt+Y"),
    separator,
    ...(routes.has("/sales/pos/") ? [{ label: "Held bills", click: () => actions.go("/sales/pos/held/") }] : []),
    ...page("Counter closing", "/sales/counter-closing/"),
    ...page("Labels", "/sales/labels/"),
    separator,
    ...page("Devices and printers…", "/admin/devices/"),
    ...page("Settings…", "/admin/"),
    { label: "My keyboard shortcuts…", click: () => actions.go("/me/shortcuts/") },
    { label: "My counter PIN…", click: () => actions.go("/me/counter-pin/") },
  ];

  // Spelled out: the ready-made one says the app's internal name (see setName in index.ts).
  const appMenu: MenuItemConstructorOptions = {
    label: "Marunthagam",
    submenu: [{ role: "about", label: "About Marunthagam" }, separator, { role: "services" }, separator, { role: "hide", label: "Hide Marunthagam" }, { role: "hideOthers" }, { role: "unhide" }, separator, { role: "quit", label: "Quit Marunthagam" }],
  };
  return [
    ...(opts.mac ? [appMenu] : []),
    { label: "&File", submenu: file },
    { label: "&Edit", submenu: edit },
    { label: "&View", submenu: view },
    ...(signedIn
      ? [
          {
            label: "&Go",
            submenu: [...goGroups, separator, { label: "Back", accelerator: "Alt+Left", click: actions.back }, { label: "Forward", accelerator: "Alt+Right", click: actions.forward }],
          },
        ]
      : []),
    ...(data?.create.length ? [{ label: "&New", submenu: data.create.map(open) }] : []),
    ...(data?.vouchers.length ? [{ label: "V&ouchers", submenu: data.vouchers.map(open) }] : []),
    ...(signedIn ? [{ label: "&Tools", submenu: tools }] : []),
    { label: "&Window", submenu: [{ label: "New window", accelerator: "CmdOrCtrl+Shift+N", click: actions.newWindow }, { label: "Next window", accelerator: "Ctrl+Tab", click: () => actions.otherWindow(1) }, { label: "Previous window", accelerator: "Ctrl+Shift+Tab", click: () => actions.otherWindow(-1) }, { role: "minimize" }, ...(opts.mac ? ([{ role: "zoom" }, { role: "front" }] as MenuItemConstructorOptions[]) : []), { role: "close" }] },
    {
      label: "&Help",
      submenu: [
        ...(signedIn ? [cmd("Keyboard shortcuts", "shortcuts", "CmdOrCtrl+/"), { label: "Help centre", accelerator: "F1", click: () => actions.go("/help/") }, ...page("Training", "/help/training/"), separator] : []),
        { label: "Check for updates…", click: actions.checkForUpdates },
        { label: "Show log folder", click: actions.showLogs },
        { role: "about" },
      ],
    },
  ];
}
