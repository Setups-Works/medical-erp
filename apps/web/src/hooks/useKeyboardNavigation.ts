"use client";

import { usePathname } from "next/navigation";
import { useEffect, useRef } from "react";
import { combosOf, matchesCombo, shortcutKeys } from "@/config/shortcuts";
import { activeScope, createAction, ctrlAAccepts, fieldsOf, isShown, nextRowIndex, rowsOf } from "@/lib/keyboardNav";
import { commandPaletteStore } from "@/stores/commandPalette";
import { counterLock } from "@/stores/counterLock";
import { shortcutSheetStore } from "@/stores/shortcutSheet";
import { isTyping, useShortcut } from "./useGoToShortcuts";

const click = (selector: string) => [...(activeScope()?.querySelectorAll<HTMLElement>(selector) ?? [])].find((el) => isShown(el) && !el.matches(":disabled"))?.click();

/** The form the keys act on: the focused one, else the only one in the open dialog or page. */
function currentForm(): HTMLFormElement | null {
  const focused = document.activeElement?.closest("form");
  if (focused) return focused;
  const forms = [...(activeScope()?.querySelectorAll("form") ?? [])].filter(isShown);
  return forms.length === 1 ? forms[0]! : null;
}

/** `requestSubmit` runs the form's own validation; a form whose Save button is disabled stays unsaved. */
function submit(form: HTMLFormElement | null) {
  if (!form || form.querySelector("button[type=submit]:disabled")) return;
  form.requestSubmit();
}

/**
 * The keys that work the same on every screen, mounted once in the frame: row movement, list paging and export, Enter to
 * the next field, save, and the Tally keys our users already know. A screen that handles a key itself calls
 * `preventDefault` and this stands aside.
 */
export function useKeyboardNavigation() {
  // The counter has its own map (POS_KEYBOARD.md): F1 is medicine information and Alt+G lower-price equivalents there.
  const pathname = usePathname();
  const counter = /^\/sales\/pos\/?$/.test(pathname);
  const onCounter = useRef(counter);
  onCounter.current = counter;

  // A "new …" page opens with the cursor in its first field, as drawers and dialogs do. Its options may still be
  // loading, so it looks for a short while, and stops as soon as the person has put focus somewhere.
  useEffect(() => {
    if (!/\/new\/?$/.test(pathname)) return;
    let tries = 0;
    const timer = window.setInterval(() => {
      const main = document.getElementById("main");
      const free = document.activeElement === document.body || document.activeElement === main;
      const first = main && free ? fieldsOf(main)[0] : undefined;
      first?.focus();
      if (first || !free || ++tries > 20) window.clearInterval(timer);
    }, 100);
    return () => window.clearInterval(timer);
  }, [pathname]);

  const create = () => {
    const scope = activeScope();
    if (scope) createAction(scope)?.click();
  };
  useShortcut("list.create-new-same", create, !counter, true);
  useShortcut("list.create-new-tally", create, !counter, true);
  useShortcut("form.save-draft", () => submit(currentForm()));
  useShortcut("form.post-submit", () => submit(currentForm()));
  useShortcut("list.export-the-current", () => click("[data-nav=export]"));
  useShortcut("list.previous-next-page", (combo) => click(combo === combosOf(shortcutKeys("list.previous-next-page"))[0] ? "[data-nav=prev-page]" : "[data-nav=next-page]"));
  useShortcut("global.help-for-the", () => shortcutSheetStore.toggle(), !counter);
  useShortcut("global.go-to-screen", () => commandPaletteStore.toggle(), !counter);
  useShortcut("global.focus-the-menu", () => document.querySelector<HTMLElement>("nav[aria-label=Main] :is([aria-current=page], a, button)")?.focus());

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.defaultPrevented || e.isComposing || counterLock.isLocked()) return;
      const target = e.target instanceof HTMLElement ? e.target : document.body;
      const handled = () => e.preventDefault();
      const ctrl = e.ctrlKey || e.metaKey;

      if (combosOf(shortcutKeys("form.accept-and-save")).some((c) => matchesCombo(e, c))) {
        const form = currentForm();
        const field = target instanceof HTMLInputElement || target instanceof HTMLTextAreaElement ? target : null;
        if (form && ctrlAAccepts(field)) {
          handled();
          submit(form);
        }
        return;
      }
      if (ctrl || e.altKey) return;

      // ---- the sidebar: ↑ ↓ through the menu
      const menu = target.closest("nav[aria-label=Main]");
      if (menu) {
        const links = [...menu.querySelectorAll<HTMLElement>("a[href], button")].filter(isShown);
        const at = nextRowIndex(links.indexOf(target), e.key, links.length);
        if (at !== null) {
          handled();
          links[at]!.focus();
        }
        return;
      }

      // ---- forms: Enter forward, Shift+Enter and Backspace in an empty field back
      const form = target.closest("form");
      const open = target.getAttribute("aria-expanded") === "true" || target.hasAttribute("aria-activedescendant");
      if (form && !onCounter.current && !open && target instanceof HTMLInputElement && target.type !== "search") {
        const back = (e.key === "Enter" && e.shiftKey) || (e.key === "Backspace" && target.value === "" && !e.repeat);
        if (back || e.key === "Enter") {
          const fields = fieldsOf(form);
          const at = fields.indexOf(target);
          const next = at < 0 ? undefined : fields[at + (back ? -1 : 1)];
          // On the last field Enter is left to the browser, which submits the form.
          if (next) {
            handled();
            next.focus();
            if (next instanceof HTMLInputElement) next.select();
          }
          return;
        }
      }

      // ---- Esc leaves a field on a page (a dialog closes itself)
      if (e.key === "Escape" && isTyping(target) && !open && !target.closest("[role=dialog], [role=listbox]")) {
        target.blur();
        return;
      }

      // ---- lists and tables: ↑ ↓ Home End
      const scope = activeScope();
      if (!scope || onCounter.current) return;
      const search = target instanceof HTMLInputElement && target.type === "search" && !open;
      if (!["ArrowDown", "ArrowUp", "Home", "End"].includes(e.key)) return;
      if (target.closest("[role=menu], [role=listbox], [role=radiogroup], [role=tablist], [role=combobox], [role=grid]")) return;
      const rows = rowsOf(scope);
      const current = rows.findIndex((row) => row === target || row.closest("li, tr")?.contains(target));
      // Elsewhere (a button, a field) the key keeps its browser meaning.
      if (current < 0 && !(search && e.key === "ArrowDown") && target !== document.body && target.id !== "main") return;
      if (current < 0 && (e.key === "Home" || e.key === "End")) return;
      if (current >= 0 && isTyping(target) && !(target instanceof HTMLInputElement && target.type === "checkbox")) return;
      // From the search box, ↓ enters the list it filters: the first row drawn after it, not a summary card above.
      const below = search && current < 0 ? rows.findIndex((row) => target.compareDocumentPosition(row) & Node.DOCUMENT_POSITION_FOLLOWING) : -1;
      const at = below >= 0 ? below : nextRowIndex(current, e.key, rows.length);
      if (at !== null) {
        handled();
        rows[at]!.focus();
        rows[at]!.scrollIntoView({ block: "nearest" });
      } else if (current === 0 && e.key === "ArrowUp") {
        const box = scope.querySelector<HTMLInputElement>("input[type=search]");
        if (box) {
          handled();
          box.focus();
        }
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, []);
}
