import { isApiError } from "@marunthagam/api-client";
import type { Tint } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";

export const COLLECTION_VIEW = "payment.collection.view";
export const COLLECTION_MANAGE = "payment.collection.manage";
export const NUMBER_SERIES_HREF = "/admin/number-series/";
export const STATUSES = ["OPEN", "CLOSED", "CANCELLED"];

/** The honest list of what this page does not do (the screen shows it as a note). */
export const NOT_BUILT_NOTE = "A collection noted here is the collector's report. It does not reduce what the customer owes: record the receipt on Receipts for that.";

export function sheetStatus(status: string | undefined): { label: string; tint: Tint } {
  switch (status) {
    case "OPEN":
      return { label: "Open", tint: "blue" };
    case "CLOSED":
      return { label: "Closed", tint: "green" };
    case "CANCELLED":
      return { label: "Cancelled", tint: "red" };
    default: {
      const t = (status ?? "").toLowerCase();
      return { label: t ? t.charAt(0).toUpperCase() + t.slice(1) : "Unknown", tint: "slate" };
    }
  }
}

/** A version conflict or a sheet that is no longer open: the dialog offers a reload instead of a retry. */
export const isStale = (e: unknown) => isApiError(e) && (e.code === "COMMON_VERSION_CONFLICT" || e.code === "PAYMENT_COLLECTION_NOT_OPEN");

/** A missing numbering series gets a pointer to where it is set up. */
export const isSeriesMissing = (e: unknown) => isApiError(e) && e.code.startsWith("TENANCY_NUMBER_SERIES");

export function collectionError(e: unknown, fallback: string): string {
  if (isApiError(e) && e.status === 428) return "Reload the sheet and try again.";
  return problemMessage(e, fallback);
}
