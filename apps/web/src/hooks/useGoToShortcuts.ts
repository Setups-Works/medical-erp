"use client";

import { useRouter } from "next/navigation";
import { useEffect, useRef } from "react";
import { toast } from "sonner";
import { canOpen, goToKeys, locate } from "@/config/nav";
import { ALL_SHORTCUTS, combosOf, isSequence, matchesCombo, shortcutById } from "@/config/shortcuts";
import { useNavItems } from "@/features/edition/queries";
import { usePermissions } from "./usePermissions";
import { counterLock } from "@/stores/counterLock";

const WINDOW_MS = 1000; // "press G, then the key, within 1 second" (KEYBOARD_SHORTCUTS.md)

/** Typing in a field must never trigger single-letter shortcuts (KEYBOARD_SHORTCUTS.md rule 3). */
export function isTyping(target: EventTarget | null): boolean {
  const el = target as { tagName?: unknown; isContentEditable?: unknown; getAttribute?: (name: string) => string | null } | null;
  if (!el || typeof el.tagName !== "string") return false;
  return el.isContentEditable === true || ["INPUT", "TEXTAREA", "SELECT"].includes(el.tagName) || el.getAttribute?.("role") === "combobox";
}

type Handler = (combo: string) => void;
/** Who answers each shortcut id. The most recently mounted wins, so a screen beats the shell (rule 2). */
const handlers = new Map<string, Handler[]>();

/**
 * Answer a shortcut from the registry (KEYBOARD_SHORTCUTS.md rule 1): `useShortcut("global.light-dark-theme", toggle)`.
 * Nobody writes `if (e.key === "F9")` in a screen. `enabled = false` leaves the key to the browser.
 */
export function useShortcut(id: string, handler: Handler, enabled = true, fallback = false) {
  const latest = useRef(handler);
  latest.current = handler;
  useEffect(() => {
    if (!enabled) return;
    const h: Handler = (combo) => latest.current(combo);
    // A fallback answers only while no screen or button has claimed the key, whatever mounted first.
    handlers.set(id, fallback ? [h, ...(handlers.get(id) ?? [])] : [...(handlers.get(id) ?? []), h]);
    return () => {
      handlers.set(id, (handlers.get(id) ?? []).filter((x) => x !== h));
    };
  }, [id, enabled, fallback]);
}

/** Modifier and F-keys work everywhere; single keys are ignored while typing (rule 3). */
const worksWhileTyping = (combo: string) => /^F\d+$/.test(combo) || /(^|\+)(Ctrl|Alt)\+/.test(combo);

/**
 * The shell's keyboard: `G` go-to and `N` create sequences, and every registered combo (`useShortcut`). Sequences go to
 * a screen only if the person may open it; a screen that isn't built says so once (rule 6).
 */
export function useGoToShortcuts() {
  const router = useRouter();
  const permissions = usePermissions();
  // A ref, so a new permission set doesn't re-bind the listener and lose a pressed G.
  const has = useRef(permissions.has);
  has.current = permissions.has;
  const items = useNavItems();

  useEffect(() => {
    const keys = goToKeys(items);
    const create = new Map(ALL_SHORTCUTS.filter((s) => s.group === "create").map((s) => [s.keys.slice(2).toLowerCase(), s]));
    let armed: "g" | "n" | null = null;
    let armedAt = 0;
    const open = (label: string, route: string | undefined, live: boolean, permission: string | undefined) => {
      const allowed = permission === undefined || permission === "all" || has.current(permission);
      if (route && live && allowed) router.push(`${route}/`);
      else if (!route || !live) toast(`${label} isn’t available yet.`, { id: "goto" });
      else toast("You don’t have access to that page.", { id: "goto" });
    };
    const onKey = (e: KeyboardEvent) => {
      if (e.defaultPrevented || counterLock.isLocked()) return;
      const typing = isTyping(e.target);
      const plain = !e.ctrlKey && !e.metaKey && !e.altKey;
      if (plain && !typing) {
        const key = e.key.toLowerCase();
        if (armed && Date.now() - armedAt <= WINDOW_MS) {
          const which = armed;
          armed = null;
          if (which === "g") {
            const item = keys.get(key);
            if (!item) return;
            e.preventDefault();
            if (canOpen(item, has.current)) router.push(`${item.route}/`);
            else open(item.label, item.route, item.live, item.permission);
          } else {
            const entry = create.get(key);
            if (!entry) return;
            e.preventDefault();
            const owner = entry.route ? locate(entry.route) : null;
            open(entry.action, entry.route, entry.live === true, owner?.permission ?? (entry.live ? "all" : undefined));
          }
          return;
        }
        armed = !e.shiftKey && (key === "g" || key === "n") ? (key as "g" | "n") : null;
        armedAt = armed ? Date.now() : 0;
      } else {
        armed = null;
      }
      for (const [id, list] of handlers) {
        const spec = shortcutById(id);
        const handler = list.at(-1);
        if (!spec || !handler || isSequence(spec.keys)) continue;
        for (const combo of combosOf(spec.keys)) {
          if (typing && !worksWhileTyping(combo)) continue;
          if (matchesCombo(e, combo)) {
            e.preventDefault();
            handler(combo);
            return;
          }
        }
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [router, items]);
}
