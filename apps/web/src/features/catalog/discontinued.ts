/**
 * Pure helpers for Discontinued items (CAT-28): dates, form <-> request, which medicines may be picked, and where an API
 * error belongs. Kept apart from utils.ts so the screen's logic is unit-tested without React.
 */
import type { DiscontinueRequest, DiscontinuedItem, ItemSummary } from "@marunthagam/api-client";
import { isApiError } from "@marunthagam/api-client";
import { DISCONTINUE_REASON_MAX, type DiscontinueForm } from "@marunthagam/validation";

/** Today as yyyy-MM-dd in the browser's local time: the date field is a calendar day, not an instant. */
export function todayIso(now: Date = new Date()): string {
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
}

/** The dialog's starting values: a new mark starts today with nothing else; an edit starts from the saved row. */
export function discontinueFormDefaults(row: DiscontinuedItem | undefined, today: string = todayIso()): DiscontinueForm {
  return {
    discontinuedAt: row?.discontinuedAt ?? today,
    reason: row?.reason ?? "",
    replacementItemId: row?.replacement?.id ?? "",
  };
}

/** The PUT body: the replacement is left out (not sent as "") when none is chosen. */
export function formToDiscontinueRequest(v: DiscontinueForm): DiscontinueRequest {
  return {
    discontinuedAt: v.discontinuedAt.trim(),
    reason: v.reason.trim(),
    replacementItemId: v.replacementItemId.trim() === "" ? undefined : v.replacementItemId.trim(),
  };
}

/** "12/200" for the reason box (characters as typed; the schema trims). */
export function reasonCounter(reason: string): string {
  return `${reason.length}/${DISCONTINUE_REASON_MAX}`;
}

/**
 * The medicines that may be picked: active and not already discontinued, and never `excludeId` (a medicine can't replace
 * itself). The API repeats every check; this keeps impossible choices out of the list.
 */
export function pickableMedicines(items: readonly ItemSummary[], excludeId?: string, includeDiscontinued = false): ItemSummary[] {
  return items.filter((i) => Boolean(i.id) && i.active !== false && (includeDiscontinued || !i.discontinued) && i.id !== excludeId);
}

/** Where an API problem is shown: under a field, or as a sentence on the form. */
export type DiscontinueErrorTarget = "discontinuedAt" | "replacementItemId" | "form";

const FIELD_FOR_CODE: Record<string, DiscontinueErrorTarget> = {
  CATALOG_ITEM_DISCONTINUE_DATE_FUTURE: "discontinuedAt",
  CATALOG_ITEM_REPLACEMENT_INVALID: "replacementItemId",
  CATALOG_ITEM_DISCONTINUE_INACTIVE: "form",
};

export function discontinueErrorTarget(code: string): DiscontinueErrorTarget {
  return FIELD_FOR_CODE[code] ?? "form";
}

/** Codes the form maps onto a field (for applyApiError). */
export const DISCONTINUE_API_FIELDS = {
  CATALOG_ITEM_DISCONTINUE_DATE_FUTURE: "discontinuedAt",
  CATALOG_ITEM_REPLACEMENT_INVALID: "replacementItemId",
} as const;

/** A 409 version conflict: someone saved this medicine after the page loaded. */
export function isVersionConflict(error: unknown): boolean {
  return isApiError(error) && error.code === "COMMON_VERSION_CONFLICT";
}

export const VERSION_CONFLICT_TEXT = "Someone else changed this medicine. The list has been reloaded; check it and try again.";

/** True for 403: the person may see the list but not change it (or neither). */
export function isForbidden(error: unknown): boolean {
  return isApiError(error) && error.status === 403;
}
