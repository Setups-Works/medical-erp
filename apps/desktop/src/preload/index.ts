import { contextBridge, ipcRenderer } from "electron";

/**
 * The narrow API the web app can see as `window.meno` (apps/desktop/AGENTS.md). No Node, no generic IPC.
 * `app`, `onNavigate` and `print` exist; local / sync / device arrive with their phases.
 */
const NAVIGATE = "meno:navigate";
const PRINT_SILENT = "meno:print-silent";
const PRINT_LIST = "meno:print-list";

contextBridge.exposeInMainWorld("meno", {
  app: {
    isDesktop: true,
    platform: process.platform,
    /** The public addresses of the web app and of marunthagam-api: meno://app must never be printed or sent. `web` is null until it is set. */
    addresses: (): { web: string | null; api: string | null } => ipcRenderer.sendSync("meno:addresses"),
    /** Keeps the web app's address on this computer; "" removes it. Null when it isn't an http(s) address. */
    setWebAddress: (url: string): Promise<{ web: string | null; api: string | null } | null> => ipcRenderer.invoke("meno:web-address-set", url),
  },
  /** Asks for a passkey in the computer's browser (SEC-13), since the app's own pages have no web address. */
  passkey: {
    ask: (request: { kind: "get" | "create"; options: unknown }): Promise<{ ok: boolean; reason?: string; answer?: Record<string, string> }> => ipcRenderer.invoke("meno:passkey-ask", request),
    cancel: (): void => ipcRenderer.send("meno:passkey-cancel"),
  },
  /** Alerts while every window is closed (NTF-01); kept on this computer, off unless switched on. */
  closedAlerts: {
    get: (): Promise<boolean> => ipcRenderer.invoke("meno:closed-alerts-get"),
    set: (on: boolean): Promise<boolean> => ipcRenderer.invoke("meno:closed-alerts-set", on),
  },
  /** Silent printing (no system dialog) on the default printer or a named one the system lists; the bill's own CSS sets the paper. */
  print: {
    silent: (request?: { deviceName?: string; copies?: number }): Promise<{ ok: boolean; reason?: string }> =>
      ipcRenderer.invoke(PRINT_SILENT, { deviceName: request?.deviceName, copies: request?.copies }),
    printers: (): Promise<string[]> => ipcRenderer.invoke(PRINT_LIST),
  },
  /** The counter's cash drawer and customer pole display (POS-13); where they are plugged in stays on this computer. */
  hardware: {
    get: (): Promise<unknown> => ipcRenderer.invoke("meno:hardware-get"),
    set: (config: unknown): Promise<unknown> => ipcRenderer.invoke("meno:hardware-set", config),
    openDrawer: (): Promise<{ ok: boolean; reason?: string }> => ipcRenderer.invoke("meno:drawer-open"),
    display: (first: string, second: string): Promise<{ ok: boolean; reason?: string }> => ipcRenderer.invoke("meno:display-show", [first, second]),
    /** One label drawn in printer dots (1 bit each, rows padded to a byte), printed `count` times on the label printer (INV-15). */
    /** What a label printer may speak; missing in an app that knows only ESC/POS. */
    labelLanguages: ["escpos", "tspl", "zpl"],
    printLabels: (job: { width: number; height: number; bits: Uint8Array; count: number }): Promise<{ ok: boolean; reason?: string }> => ipcRenderer.invoke("meno:label-print", job),
  },
  /** This computer's registration, kept encrypted by the OS keystore (DSK-05); wipe when the server retires it. */
  device: {
    get: (): Promise<{ id: string; name: string } | null> => ipcRenderer.invoke("meno:device-get"),
    set: (record: { id: string; name: string }): Promise<boolean> => ipcRenderer.invoke("meno:device-set", { id: record.id, name: record.name }),
    wipe: (): Promise<boolean> => ipcRenderer.invoke("meno:device-wipe"),
    publicKey: (): Promise<string | null> => ipcRenderer.invoke("meno:device-public-key"),
  },
  /** Bills that could not reach the server (SEC-02): signed and kept encrypted until the server answers. */
  offline: {
    add: (bill: { key: string; payload: string }): Promise<boolean> => ipcRenderer.invoke("meno:offline-add", { key: bill.key, payload: bill.payload }),
    /** As add, numbered from this computer's own series; docType is INV or CN. Null: nothing was kept. */
    issue: (bill: { key: string; payload: string; docType: string }): Promise<{ docNo: string | null } | null> =>
      ipcRenderer.invoke("meno:offline-issue", { key: bill.key, payload: bill.payload, docType: bill.docType }),
    pending: (): Promise<{ deviceId: string; key: string; issuedAt: string; payload: string; signature: string }[]> => ipcRenderer.invoke("meno:offline-pending"),
    remove: (key: string): Promise<boolean> => ipcRenderer.invoke("meno:offline-remove", key),
  },
  /** Bills put on hold without a connection, kept encrypted on this computer. */
  held: {
    put: (bill: { key: string; json: string }): Promise<boolean> => ipcRenderer.invoke("meno:held-put", { key: bill.key, json: bill.json }),
    list: (): Promise<{ key: string; json: string }[]> => ipcRenderer.invoke("meno:held-list"),
    remove: (key: string): Promise<boolean> => ipcRenderer.invoke("meno:held-remove", key),
  },
  /** The read-only copy of the counter's branch for billing offline (DSK-02), kept encrypted on this computer. */
  catalogue: {
    save: (json: string): Promise<boolean> => ipcRenderer.invoke("meno:catalogue-save", json),
    /** Only the parts that changed. False when they don't fit what is kept: take the whole copy again. */
    apply: (change: { head: string; parts: { no: number; hash: string; items: string }[]; hashes: Record<string, string>; reset: boolean }): Promise<boolean> => ipcRenderer.invoke("meno:catalogue-apply", change),
    load: (): Promise<string | null> => ipcRenderer.invoke("meno:catalogue-load"),
    clear: (): Promise<boolean> => ipcRenderer.invoke("meno:catalogue-clear"),
  },
  /** Who is signed in, so a restart without a connection stays signed in until they sign out. No password or token. */
  session: {
    save: (json: string): Promise<boolean> => ipcRenderer.invoke("meno:session-save", json),
    load: (): Promise<string | null> => ipcRenderer.invoke("meno:session-load"),
    /** The same, with whose offline copy this computer holds, so a start needn't read the whole copy. */
    kept: (): Promise<{ session: string; copy: { tenantId?: unknown; userId?: unknown; maxAgeHours?: unknown } } | null> => ipcRenderer.invoke("meno:session-kept"),
    clear: (): Promise<boolean> => ipcRenderer.invoke("meno:session-clear"),
  },
  /** The latest time the server told this computer (LIC-07), in milliseconds. */
  serverTime: (): Promise<number | null> => ipcRenderer.invoke("meno:server-time"),
  /** Emergency backup of the waiting bills (DSK-06), protected by a passphrase. */
  backup: {
    export: (passphrase: string): Promise<{ ok: boolean; reason?: string; bills?: number }> => ipcRenderer.invoke("meno:backup-export", passphrase),
    restore: (passphrase: string): Promise<{ ok: boolean; reason?: string; bills?: number }> => ipcRenderer.invoke("meno:backup-restore", passphrase),
  },
  /** The signed license certificate (LIC-04), kept for offline use; the web app verifies it. */
  license: {
    save: (certificate: string): Promise<boolean> => ipcRenderer.invoke("meno:license-save", certificate),
    get: (): Promise<string | null> => ipcRenderer.invoke("meno:license-get"),
  },
  /** Idle lock (SEC-09): the computer sat idle, or its screen was locked. Returns an unsubscribe function. */
  onIdleLock(handler: () => void): () => void {
    const listener = () => handler();
    ipcRenderer.on("meno:idle-lock", listener);
    return () => ipcRenderer.removeListener("meno:idle-lock", listener);
  },
  /** The menu bar follows the signed-in person's menu (NAV-03); null when nobody is signed in. */
  menu: {
    set: (data: unknown): void => ipcRenderer.send("meno:menu-set", data),
  },
  /** Native menu → an app command (command search, theme, sign out…). Returns an unsubscribe function. */
  onCommand(handler: (command: string) => void): () => void {
    const listener = (_e: unknown, command: unknown) => {
      if (typeof command === "string") handler(command);
    };
    ipcRenderer.on("meno:command", listener);
    return () => ipcRenderer.removeListener("meno:command", listener);
  },
  /** Native menu → SPA route change (NAV-03). Returns an unsubscribe function. */
  onNavigate(handler: (route: string) => void): () => void {
    const listener = (_e: unknown, route: unknown) => {
      if (typeof route === "string" && route.startsWith("/") && !route.startsWith("//")) handler(route);
    };
    ipcRenderer.on(NAVIGATE, listener);
    return () => ipcRenderer.removeListener(NAVIGATE, listener);
  },
});
