import { deviceBridge } from "./desktopDevice";

/** Pages that open without a connection or a sign-in, from what the browser kept (public/field-sw.js). */
const OFFLINE_PAGES = ["/wholesale/salesman-orders"];

export const opensOffline = (pathname: string) => OFFLINE_PAGES.includes(pathname.replace(/\/$/, ""));

let workOpen = false;
/** Set while something is being typed on an offline page, so it isn't closed when the connection returns. */
export const setOfflineWorkOpen = (open: boolean) => {
  workOpen = open;
};
export const isOfflineWorkOpen = () => workOpen;

/**
 * Lets this page be opened again without a connection. Its worker is limited to the page's own path and keeps only the page and
 * the app's static files, never an API answer. Not in development, where MSW is the worker, nor in the desktop app.
 */
export function keepPageForOffline() {
  if (process.env.NODE_ENV !== "production" || !("serviceWorker" in navigator) || deviceBridge()) return;
  navigator.serviceWorker
    .register("/field-sw.js", { scope: "/wholesale/salesman-orders/" })
    .then(() => navigator.serviceWorker.getRegistration("/wholesale/salesman-orders/"))
    .then((r) => {
      const files = performance.getEntriesByType("resource").map((e) => e.name).filter((u) => u.startsWith(`${location.origin}/_next/static/`));
      (r?.active ?? r?.waiting ?? r?.installing)?.postMessage({ keep: files });
    })
    .catch(() => undefined); // Only opening it offline is lost; the page works.
}
