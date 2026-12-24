import { isApiError } from "@marunthagam/api-client";
import { formatDate, type Tint } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";

export const INSPECTION_VIEW_PERMISSION = "returns.inspection.view";
export const INSPECTION_MANAGE_PERMISSION = "returns.inspection.manage";

export const INSPECTION_EMPTY = "No returned items waiting for inspection.";
export const INSPECTION_EMPTY_INSPECTED = "Nothing has been inspected yet.";
export const INSPECTION_EMPTY_ALL = "No returned items yet. Returns are drafted from Create sales return.";
export const INSPECTION_EMPTY_FILTERED = "No returned items match.";
/** Said on the page, always: the decision is recorded, nothing is moved. */
export const INSPECTION_NOT_BUILT = "Recording the result does not move stock: saleable lines go back when the return is posted. The damaged-stock bucket is not built yet.";
export const INSPECTION_NO_MANAGE = "You can see returned items but not record a result. Ask the business owner if you need to.";
export const INSPECTION_STALE = "Someone else changed this line. Reload.";
export const WALK_IN = "Walk-in customer";

/** The status tabs. The codes are the API's (`statuses` in /options); the wording is the screen's. */
export const INSPECTION_TABS: { value: string; label: string }[] = [
  { value: "PENDING", label: "Pending" },
  { value: "INSPECTED", label: "Inspected" },
  { value: "ALL", label: "All" },
];

export const inspectionCustomer = (name: string | null | undefined): string => (name && name.trim() ? name.trim() : WALK_IN);

/** marunthagam-api writes the RETURNS_INSPECTION_ messages for people, so they are shown as sent; a version clash gets the screen's own words. */
export function inspectionErrorMessage(error: unknown, fallback: string): string {
  if (isApiError(error)) {
    if (error.code === "COMMON_VERSION_CONFLICT") return INSPECTION_STALE;
    if (error.code.startsWith("RETURNS_INSPECTION_") && error.detail) return error.detail;
  }
  return problemMessage(error, fallback);
}

/** The line changed under the person (a version clash, or its return was posted meanwhile): the only way on is to reload. */
export const isInspectionStale = (error: unknown): boolean => isApiError(error) && (error.code === "COMMON_VERSION_CONFLICT" || error.code === "RETURNS_INSPECTION_NOT_DRAFT");

/** A bad search is a problem with what was typed, not a failed load. */
export const isInspectionSearchError = (error: unknown): boolean => isApiError(error) && error.code === "RETURNS_INSPECTION_SEARCH_TOO_SHORT";

/** The word and colour of a saved result. Colour is never the only signal: the word is always there. */
export function resultBadge(result: string | null | undefined, label?: string): { label: string; tint: Tint } {
  const text = label ?? (result ? result.charAt(0) + result.slice(1).toLowerCase() : "");
  switch (result) {
    case "SALEABLE":
      return { label: text, tint: "green" };
    case "DAMAGED":
      return { label: text, tint: "amber" };
    case "EXPIRED":
      return { label: text, tint: "red" };
    default:
      return { label: "Not inspected", tint: "slate" };
  }
}

/** What to show beside the choice: the batch's expiry date, and whether it has already passed. `today` is yyyy-MM-dd. */
export function expiryHint(batchExpiry: string | null | undefined, today: string): { text: string; passed: boolean } | null {
  if (!batchExpiry) return null;
  const passed = batchExpiry < today;
  return { text: `${passed ? "Expired" : "Expires"} ${formatDate(batchExpiry)}`, passed };
}

/** "2.0000" → "2", "1.5000" → "1.5": quantities are stored at 4 decimals but read without the trailing zeros. */
export function plainQty(v: string | undefined): string {
  if (!v) return "";
  return v.includes(".") ? v.replace(/0+$/, "").replace(/\.$/, "") : v;
}

/** The one line the person can save: a choice that differs from what is stored, or a changed note. */
export function inspectionChanged(saved: { result?: string | null; note?: string | null }, draft: { result: string; note: string }): boolean {
  return draft.result !== "" && (draft.result !== (saved.result ?? "") || draft.note.trim() !== (saved.note ?? "").trim());
}

/** Today as yyyy-MM-dd on this computer's clock (the expiry hint only; the API decides nothing from it). */
export const todayIso = (): string => {
  const n = new Date();
  return `${n.getFullYear()}-${String(n.getMonth() + 1).padStart(2, "0")}-${String(n.getDate()).padStart(2, "0")}`;
};
