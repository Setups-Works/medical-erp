import { d } from "@meno/billing-engine";
import { isApiError } from "@meno/api-client";
import { problemMessage } from "@/lib/problem";

export const SALES_RETURN_PERMISSION = "returns.sales.view";
export const WALK_IN_CUSTOMER = "Walk-in customer";
export const SALES_RETURN_EMPTY = "No sales returns yet. Returns appear here once counter billing and returns are in.";
export const SALES_RETURN_EMPTY_FILTERED = "No sales returns match.";
export const NOT_BUILT_YET = "Not built yet";

/** The name kept on the return (or the customer's); a walk-in with no name reads "Walk-in customer". */
export const customerLabel = (name: string | null | undefined): string => (name && name.trim() ? name.trim() : WALK_IN_CUSTOMER);

/** "1 line" / "3 lines" for the return's line count. */
export const linesText = (count: number | undefined): string => `${count ?? 0} ${count === 1 ? "line" : "lines"}`;

/** meno-api writes the RETURNS_SALES_ messages for people, so they are shown as sent; the shared codes get their usual wording. */
export function salesReturnErrorMessage(error: unknown, fallback: string): string {
  if (isApiError(error) && error.code.startsWith("RETURNS_SALES_") && error.detail) return error.detail;
  return problemMessage(error, fallback);
}

/** A bad date range is a problem with what was picked, not a failed load, so the screen says so and offers no "Try again". */
export const isDateRangeError = (error: unknown): boolean => isApiError(error) && error.code === "RETURNS_SALES_DATE_RANGE_INVALID";

/** What a line says about going back on the shelf. Only a line marked saleable is restocked when the return is posted. */
export function restockLabel(state: string | undefined): string {
  switch (state) {
    case "SALEABLE":
      return "Saleable, goes back to stock";
    case "NOT_SALEABLE":
      return "Not saleable, not restocked";
    case "PENDING":
      return "Not decided yet";
    default: {
      const t = (state ?? "").replaceAll("_", " ").toLowerCase().trim();
      return t ? t.charAt(0).toUpperCase() + t.slice(1) : "Unknown";
    }
  }
}

/** The details page of one return: served at /sales/returns/detail?id= because the static export can't pre-render ids (ADR-0003). */
export const SALES_RETURNS_HREF = "/sales/returns/";
export const salesReturnHref = (id: string): string => `/sales/returns/detail/?id=${encodeURIComponent(id)}`;

/** The short mark on a line of the details page. Only a line marked saleable goes back on the shelf, and only when the return is posted. */
export function restockMark(state: string | undefined): string {
  switch (state) {
    case "SALEABLE":
      return "Goes back to stock";
    case "NOT_SALEABLE":
      return "Not saleable, stays out";
    case "PENDING":
      return "Decide at posting";
    default:
      return restockLabel(state);
  }
}

/** The label of an action the API lists as not available. */
export function actionLabel(key: string | undefined): string {
  switch (key) {
    case "NEW_RETURN":
      return "New sales return";
    case "EXCHANGE":
      return "Exchange";
    default: {
      const t = (key ?? "").replaceAll("_", " ").toLowerCase().trim();
      return t ? t.charAt(0).toUpperCase() + t.slice(1) : "Action";
    }
  }
}

/** "12.0000" → "12", "2.5000" → "2.5": quantities and rates are stored at 4 decimals but read without the trailing zeros. */
export const plainNumber = (v: string | undefined): string => (v ? d(v).toString() : "");
