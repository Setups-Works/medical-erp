import { isApiError } from "@marunthagam/api-client";
import type { Tint } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";

export const REPLACEMENT_VIEW = "returns.replacement.view";
export const REPLACEMENT_MANAGE = "returns.replacement.manage";
export const NUMBER_SERIES_HREF = "/admin/number-series/";

/** The honest list of what this page does not do (shown as a note). */
export const REPLACEMENT_NOTE =
  "A replacement here is a promise tracked against a customer's return. The goods go out on an invoice whose lines are marked as replacement; record that invoice here to tick the promise off. This page posts no credit note and moves no stock or money. A return is either replaced or credited, not both.";

export function replacementStatus(status: string | undefined): { label: string; tint: Tint } {
  switch (status) {
    case "OPEN":
      return { label: "Open", tint: "amber" };
    case "FULFILLED":
      return { label: "Fulfilled", tint: "green" };
    case "CANCELLED":
      return { label: "Cancelled", tint: "red" };
    default:
      return { label: status ?? "Unknown", tint: "slate" };
  }
}

/** A version conflict or a replacement that is no longer open: the dialog offers a reload instead of a retry. */
export const isStale = (e: unknown) => isApiError(e) && (e.code === "COMMON_VERSION_CONFLICT" || e.code === "RETURNS_REPLACEMENT_NOT_OPEN");
export const isSeriesMissing = (e: unknown) => isApiError(e) && e.code.startsWith("TENANCY_NUMBER_SERIES");

export function replacementError(e: unknown, fallback: string): string {
  if (isApiError(e) && e.status === 428) return "Reload the replacement and try again.";
  return problemMessage(e, fallback);
}
