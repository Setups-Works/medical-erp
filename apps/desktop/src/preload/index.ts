import { contextBridge, ipcRenderer } from "electron";

/**
 * The narrow API the web app can see as `window.meno` (apps/desktop/AGENTS.md). No Node, no generic IPC.
 * Only `app` exists in this step; local / sync / print / device arrive with their phases.
 */
const NAVIGATE = "meno:navigate";

contextBridge.exposeInMainWorld("meno", {
  app: { isDesktop: true, platform: process.platform },
  /** Native menu → SPA route change (NAV-03). Returns an unsubscribe function. */
  onNavigate(handler: (route: string) => void): () => void {
    const listener = (_e: unknown, route: unknown) => {
      if (typeof route === "string" && route.startsWith("/") && !route.startsWith("//")) handler(route);
    };
    ipcRenderer.on(NAVIGATE, listener);
    return () => ipcRenderer.removeListener(NAVIGATE, listener);
  },
});
