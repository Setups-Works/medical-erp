import { isApiError } from "@marunthagam/api-client";
import { problemMessage } from "@/lib/problem";

export const SALES_CREDIT_NOTE_PERMISSION = "returns.creditnote.view";
export const SALES_CREDIT_NOTE_EMPTY = "No credit notes yet. Credit notes appear here once counter billing and returns are in.";
export const SALES_CREDIT_NOTE_EMPTY_FILTERED = "No credit notes match.";
export const SETTLEMENT_UNDECIDED = "Not decided";

/** What a note says about how the customer is settled: the API's label, or "Not decided" while it has none. */
export const settleText = (label: string | null | undefined): string => (label && label.trim() ? label.trim() : SETTLEMENT_UNDECIDED);

/** marunthagam-api writes the RETURNS_CREDIT_NOTE_ messages for people, so they are shown as sent; the shared codes get their usual wording. */
export function salesCreditNoteErrorMessage(error: unknown, fallback: string): string {
  if (isApiError(error) && error.code.startsWith("RETURNS_CREDIT_NOTE_") && error.detail) return error.detail;
  return problemMessage(error, fallback);
}

/** A bad date range is a problem with what was picked, not a failed load, so the screen says so and offers no "Try again". */
export const isCreditNoteDateRangeError = (error: unknown): boolean => isApiError(error) && error.code === "RETURNS_CREDIT_NOTE_DATE_RANGE_INVALID";

/** The label of an action the API lists as not available. */
export function creditNoteActionLabel(key: string | undefined): string {
  switch (key) {
    case "NEW_CREDIT_NOTE":
      return "New credit note";
    case "REFUND":
      return "Refund";
    case "ADJUST_OUTSTANDING":
      return "Adjust against outstanding";
    case "CARRY_FORWARD":
      return "Use on future bills";
    case "PRINT":
      return "Print";
    default: {
      const t = (key ?? "").replaceAll("_", " ").toLowerCase().trim();
      return t ? t.charAt(0).toUpperCase() + t.slice(1) : "Action";
    }
  }
}

/** Only the header action is a button; the other actions are explained in the "Not built yet" block. */
export const HEADER_ACTION_KEY = "NEW_CREDIT_NOTE";
