/**
 * The keyboard movement every screen shares (KEYBOARD_SHORTCUTS.md "Lists" and "Forms"): pure decisions first, then the
 * few DOM lookups, so a screen gets the keys by using the @marunthagam/ui parts and writes no key handling of its own.
 */

/** Where ↑ ↓ Home End land in a list of `count` rows. `current` is -1 when no row has focus; null leaves the list. */
export function nextRowIndex(current: number, key: string, count: number): number | null {
  if (count <= 0) return null;
  if (key === "Home") return 0;
  if (key === "End") return count - 1;
  if (key === "ArrowDown") return current < 0 ? 0 : Math.min(count - 1, current + 1);
  if (key === "ArrowUp") return current > 0 ? current - 1 : null;
  return null;
}

/**
 * Tally's Ctrl+A accepts a screen; a browser's selects a field's text. Accept only when selecting would change nothing:
 * not a text field, an empty one, or one already wholly selected. So the first press selects and the second saves.
 */
export function ctrlAAccepts(field: { value: string; selectionStart: number | null; selectionEnd: number | null } | null): boolean {
  if (!field || field.value === "") return true;
  // Number and date inputs report no selection; their text is replaced by typing anyway.
  if (field.selectionStart === null) return true;
  return field.selectionStart === 0 && field.selectionEnd === field.value.length;
}

const FIELD = "input:not([type=hidden]):not([type=checkbox]):not([type=radio]):not([type=button]):not([type=submit]):not([type=file]), textarea, button[role=combobox]";

/** Drawn and able to take focus: not `display:none`, `visibility:hidden` or the inside of a closed section. */
export const isShown = (el: Element) => el.getClientRects().length > 0 && el.checkVisibility({ visibilityProperty: true });

/** The fields Enter walks through, in the order they are drawn: enabled, visible and editable. */
export const fieldsOf = (scope: ParentNode): HTMLElement[] =>
  [...scope.querySelectorAll<HTMLElement>(FIELD)].filter((el) => !el.matches(":disabled, [readonly], [tabindex='-1']") && isShown(el));

/** An open dialog owns the keyboard; otherwise the page does. */
export const activeScope = (): HTMLElement | null => [...document.querySelectorAll<HTMLElement>("[role=dialog], [role=alertdialog]")].filter(isShown).at(-1) ?? document.getElementById("main");

/** Every list and table row in `scope` (shared parts and hand-drawn hairline lists), as the thing to focus: the row itself, or the first control inside it. */
export function rowsOf(scope: ParentNode): HTMLElement[] {
  const rows = [...scope.querySelectorAll<HTMLElement>("ul.divide-y > li, [data-slot=datalist] li, table tbody tr")].filter(isShown);
  return rows.flatMap((row) => {
    if (row.tabIndex >= 0) return [row];
    const inside = [...row.querySelectorAll<HTMLElement>("a[href], button:not([disabled]), input:not([disabled])")].find(isShown);
    if (inside) return [inside];
    // A read-only table row still takes focus, so a long register can be read with the arrows. A line of a small
    // summary list with nothing to open is not a stop.
    if (row.tagName !== "TR") return [];
    row.tabIndex = -1;
    return [row];
  });
}

/**
 * The page's "New …" action for `C`, when the screen didn't register one itself (NewButton): the header's first, else one
 * that stands outside any form, row or table (many screens draw their own header). It only ever opens a form.
 */
export function createAction(scope: ParentNode): HTMLElement | null {
  const named = (el: HTMLElement) => isShown(el) && !el.matches(":disabled") && (/(^|-)(new|add|create)(-|$)/.test(el.dataset.testid ?? "") || /^(add|new|create)\b/i.test((el.textContent ?? "").trim()));
  const header = [...scope.querySelectorAll<HTMLElement>("[data-slot=page-actions] :is(button, a)")].find(named);
  return header ?? [...scope.querySelectorAll<HTMLElement>("button, a")].find((el) => !el.closest("form, li, table") && named(el)) ?? null;
}
