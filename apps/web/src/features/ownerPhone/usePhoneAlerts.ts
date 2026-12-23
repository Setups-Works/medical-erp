"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { useSessionUser } from "@/lib/session";
import { alertMessage, newAlerts, type Alert } from "./alerts";

export const ALERT_POLL_MS = 60_000;
const SCOPE = "/dashboard/owner/";

export type PhoneAlertState = "unsupported" | "off" | "on" | "blocked";

/** Android shows a notification only through a service worker. Not in development, where MSW is the worker. */
async function worker(): Promise<ServiceWorkerRegistration | undefined> {
  if (process.env.NODE_ENV !== "production" || !("serviceWorker" in navigator)) return undefined;
  await navigator.serviceWorker.register("/owner-sw.js", { scope: SCOPE });
  return navigator.serviceWorker.getRegistration(SCOPE);
}

async function show(title: string, body: string) {
  const options = { body, tag: "meno-owner", icon: "/owner-icon.svg", data: { url: SCOPE } };
  try {
    const registration = await worker();
    if (registration?.active) await registration.showNotification(title, options);
    else new Notification(title, options);
  } catch {
    // The list on the page still shows it.
  }
}

/**
 * "Tell me on this phone": the browser's own notifications and the app icon's count, for what arrives while this page is
 * open (also in the background, as long as the phone lets the tab run). No push service or outside account (ADR-0029).
 * The choice is per person and per device, so it stays in this browser.
 */
export function usePhoneAlertChoice() {
  const user = useSessionUser();
  const key = `meno-phone-alerts:${user?.id ?? ""}`;
  const [state, setState] = useState<PhoneAlertState>("unsupported");

  useEffect(() => {
    if (typeof Notification === "undefined") return setState("unsupported");
    setState(Notification.permission === "denied" ? "blocked" : Notification.permission === "granted" && localStorage.getItem(key) === "on" ? "on" : "off");
  }, [key]);

  const turnOn = useCallback(async () => {
    const answer = await Notification.requestPermission();
    if (answer !== "granted") return setState(answer === "denied" ? "blocked" : "off");
    localStorage.setItem(key, "on");
    await worker().catch(() => undefined);
    setState("on");
  }, [key]);

  const turnOff = useCallback(() => {
    localStorage.removeItem(key);
    setState("off");
  }, [key]);

  return { state, turnOn, turnOff };
}

/** Announces what arrives while the choice is on, and keeps the app icon's count. `current` is null until it has loaded. */
export function useAnnounceAlerts(state: PhoneAlertState, current: Alert[] | null, unread: number) {
  const seen = useRef<Set<string> | null>(null);
  const signature = current?.map((a) => a.key).join("|");
  useEffect(() => {
    if (!current) return;
    const message = state === "on" ? alertMessage(newAlerts(seen.current, current)) : null;
    seen.current = new Set([...(seen.current ?? []), ...current.map((a) => a.key)]);
    if (message) void show(message.title, message.body);
    // eslint-disable-next-line react-hooks/exhaustive-deps -- the keys say when something changed
  }, [signature, state]);

  useEffect(() => {
    const badge = navigator as Navigator & { setAppBadge?: (n: number) => Promise<void>; clearAppBadge?: () => Promise<void> };
    const done = state === "on" && unread > 0 ? badge.setAppBadge?.(unread) : badge.clearAppBadge?.();
    done?.catch(() => undefined);
  }, [state, unread]);
}
