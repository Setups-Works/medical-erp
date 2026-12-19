import { contextBridge, ipcRenderer } from "electron";

/**
 * The narrow API the web app can see as `window.meno` (apps/desktop/AGENTS.md). No Node, no generic IPC.
 * `app`, `onNavigate` and `print` exist; local / sync / device arrive with their phases.
 */
const NAVIGATE = "meno:navigate";
const PRINT_SILENT = "meno:print-silent";
const PRINT_LIST = "meno:print-list";

contextBridge.exposeInMainWorld("meno", {
  app: { isDesktop: true, platform: process.platform },
  /** Silent printing (no system dialog) on the default printer or a named one the system lists; the bill's own CSS sets the paper. */
  print: {
    silent: (request?: { deviceName?: string; copies?: number }): Promise<{ ok: boolean; reason?: string }> =>
      ipcRenderer.invoke(PRINT_SILENT, { deviceName: request?.deviceName, copies: request?.copies }),
    printers: (): Promise<string[]> => ipcRenderer.invoke(PRINT_LIST),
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
