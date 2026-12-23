"use client";

import { useSyncExternalStore } from "react";

/**
 * This tab works in the practice company (AUT-12), not in the real business. Kept for the tab only, so a reload stays
 * in practice and another tab stays real. It grants nothing: `lib/api.ts` asks the server for the practice token each
 * time the session is renewed. Entering and leaving always reload the page, so no list, draft or cached figure of one
 * business is ever shown in the other.
 */
const KEY = "meno.practising";
const HOME = "/onboarding/practice/";

function read(): boolean {
  try {
    return typeof window !== "undefined" && sessionStorage.getItem(KEY) === "1";
  } catch {
    return false; // storage blocked: practice can't be kept, so everything stays in the real business
  }
}

export const isPractising = read;

export function enterPractice(to: string) {
  sessionStorage.setItem(KEY, "1");
  window.location.assign(to);
}

/** Forgets practice without moving, for signing out. */
export function forgetPractice() {
  if (read()) sessionStorage.removeItem(KEY);
}

export function leavePractice() {
  forgetPractice();
  window.location.assign(HOME);
}

/** Changes only with a page load, so there is nothing to subscribe to. */
const never = () => () => undefined;
export const usePractising = () => useSyncExternalStore(never, read, () => false);
