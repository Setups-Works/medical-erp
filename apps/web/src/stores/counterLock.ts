"use client";

import { useSyncExternalStore } from "react";

/**
 * The counter lock screen (PLT-10). Kept for this tab so reloading a locked page stays locked. It hides the screen and
 * asks who is there; what a person may do is still decided by the API from their own session.
 */
const KEY = "meno.counter-locked";
const listeners = new Set<() => void>();
let locked: boolean | null = null;

function read(): boolean {
  if (locked === null) {
    try {
      locked = window.sessionStorage.getItem(KEY) === "1";
    } catch {
      locked = false;
    }
  }
  return locked;
}

function write(next: boolean) {
  locked = next;
  try {
    if (next) window.sessionStorage.setItem(KEY, "1");
    else window.sessionStorage.removeItem(KEY);
  } catch {
    /* storage blocked: the lock lasts until a reload */
  }
  listeners.forEach((l) => l());
}

export const counterLock = {
  lock: () => write(true),
  unlock: () => write(false),
  isLocked: () => (typeof window === "undefined" ? false : read()),
  subscribe: (listener: () => void) => {
    listeners.add(listener);
    return () => {
      listeners.delete(listener);
    };
  },
};

export const useCounterLocked = () => useSyncExternalStore(counterLock.subscribe, read, () => false);

/**
 * A change of user at the counter keeps the screen's language until the next full load: redrawing in another language
 * would empty the bill being made.
 */
let heldLanguage: string | null = null;
export const languageHold = {
  get: () => heldLanguage,
  set: (code: string | null) => {
    heldLanguage = code;
  },
};
