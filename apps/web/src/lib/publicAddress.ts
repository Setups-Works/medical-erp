import { env } from "@/config/env";

/**
 * The addresses other people and programs can reach. In a browser that is the page's own address. In the desktop app the
 * pages live at meno://app, which nobody else can open, so the app hands over the real ones (`window.meno.app.addresses`).
 */
type Addresses = { web: string | null; api: string | null };
type AppBridge = { isDesktop?: boolean; addresses?(): Addresses; setWebAddress?(url: string): Promise<Addresses | null> };

export const appBridge = (): AppBridge | null => (typeof window === "undefined" ? null : ((window as unknown as { meno?: { app?: AppBridge } }).meno?.app ?? null));

/** Where a customer opens a link or a bill's QR. Null in a desktop app that hasn't been told: then nothing is printed or sent. */
export function publicWebOrigin(): string | null {
  if (typeof window === "undefined") return null;
  const app = appBridge();
  return app?.isDesktop ? (app.addresses?.().web ?? null) : window.location.origin;
}

/** Where another program calls marunthagam-api. */
export function publicApiOrigin(): string {
  if (env.apiBaseUrl) return env.apiBaseUrl;
  if (typeof window === "undefined") return "";
  const app = appBridge();
  return app?.isDesktop ? (app.addresses?.().api ?? "") : window.location.origin;
}

/** Shown where a public link would be, in a desktop app without the web address. */
export const NO_WEB_ADDRESS = "Set the web address under Devices on this computer to get the link.";
