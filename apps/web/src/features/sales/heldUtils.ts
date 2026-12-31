import { isApiError } from "@marunthagam/api-client";
import { formatMoney, type Tint } from "@marunthagam/ui";
import { format, parseISO } from "date-fns";
import { problemMessage } from "@/lib/problem";

export const HELD_HREF = "/sales/pos/held/";
export const HELD_PAGE_SIZE = 25;
export const UNNAMED_BILL = "Unnamed bill";
export const WALK_IN = "Walk-in customer";
/** Said under the list and in the drawer: what a held bill is (POS-09; it keeps its stock aside, INV-17). */
export const HELD_NOTE = "A held bill keeps its stock aside until it is recalled or discarded, and its prices and tax are worked out at the counter when the bill is recalled.";
export const HELD_EMPTY = "No suspended bills. A bill held at the counter shows up here.";
export const RESUME_LABEL = "Recall at the counter";
/** Opens the counter with its held bills listed (F7); recalling there takes the bill off this list. */
export const RESUME_HREF = "/sales/pos/?recall=1";

export type HeldStatusChoice = "HELD" | "DISCARDED" | "ALL";
export const STATUS_OPTIONS: { value: HeldStatusChoice; label: string }[] = [
  { value: "HELD", label: "Open" },
  { value: "DISCARDED", label: "Discarded" },
  { value: "ALL", label: "All" },
];

/** Status as the API sends it → label and badge tint. Unknown statuses are shown as sent, in sentence case. */
export function heldStatus(status: string | undefined): { label: string; tint: Tint } {
  switch (status) {
    case "HELD":
      return { label: "On hold", tint: "amber" };
    case "DISCARDED":
      return { label: "Discarded", tint: "slate" };
    case "RESUMED":
      return { label: "Resumed", tint: "green" };
    default: {
      const t = (status ?? "").toLowerCase();
      return { label: t ? t.charAt(0).toUpperCase() + t.slice(1) : "Unknown", tint: "slate" };
    }
  }
}

/** Only a bill that is still on hold can be discarded (the API checks again). */
export const canDiscardHeld = (status: string | undefined) => status === "HELD";

export const billName = (label: string | undefined | null) => label?.trim() || UNNAMED_BILL;
export const customerName = (name: string | undefined | null) => name?.trim() || WALK_IN;

/** 08 Dec 2026 · 02:15 pm (DESIGN_LANGUAGE §8). */
export function exactTime(iso: string | undefined | null): string {
  if (!iso) return "";
  return format(parseISO(iso), "dd MMM yyyy · hh:mm a").replace(/AM$/, "am").replace(/PM$/, "pm");
}

/** "Just now", "5 minutes ago", "3 hours ago", "Yesterday", "4 days ago", then the date. `now` is for tests. */
export function relativeTime(iso: string | undefined | null, now: number = Date.now()): string {
  if (!iso) return "";
  const at = parseISO(iso).getTime();
  const mins = Math.floor((now - at) / 60_000);
  if (mins < 1) return "Just now";
  if (mins < 60) return `${mins} ${mins === 1 ? "minute" : "minutes"} ago`;
  const hours = Math.floor(mins / 60);
  if (hours < 24) return `${hours} ${hours === 1 ? "hour" : "hours"} ago`;
  const days = Math.floor(hours / 24);
  if (days === 1) return "Yesterday";
  if (days < 7) return `${days} days ago`;
  return format(parseISO(iso), "dd MMM yyyy");
}

/** A rate / MRP as the counter sent it: whole rupees and paise in the usual way, more decimals untouched. */
export function sentAmount(value: string | undefined | null): string {
  if (!value) return "—";
  return /^\d+(\.\d{1,2})?$/.test(value) ? formatMoney(value) : `₹${value}`;
}

export const sentDiscount = (value: string | undefined | null) => (value ? `${value}%` : "—");

/** "10" or "10 + 1 free". */
export const qtyWithFree = (qty: string | undefined, free: string | undefined) => (free && free !== "0" ? `${qty ?? ""} + ${free} free` : (qty ?? ""));

/** Friendly messages for the codes this feature knows; the screens never show raw server text for any other code. */
const MESSAGES: Record<string, string> = {
  COMMON_VERSION_CONFLICT: "Someone else changed this bill just now. The list has been reloaded; check it and try again.",
  COMMON_PRECONDITION_REQUIRED: "Reload the page and try again.",
  COMMON_PERMISSION_DENIED: "You don't have permission to do this. Ask the business owner if you need it.",
  SALES_HELD_NOT_FOUND: "This suspended bill doesn't exist any more. The list has been reloaded.",
  SALES_HELD_NOT_HELD: "This bill is no longer on hold, so it can't be discarded. The list has been reloaded.",
};
/** Codes whose server text is already written for the person (short search, wrong filter). */
const SERVER_TEXT = new Set(["SALES_HELD_SEARCH_TOO_SHORT", "SALES_HELD_STATUS_INVALID"]);

export function heldErrorMessage(error: unknown, fallback: string): string {
  if (!isApiError(error)) return fallback;
  const known = MESSAGES[error.code];
  if (known) return known;
  if (SERVER_TEXT.has(error.code)) return problemMessage(error, fallback);
  // Codes shared by every screen (validation, network, 401/403/5xx) have their own friendly wording in problemMessage.
  return error.code.startsWith("HTTP_") || error.code === "NETWORK_ERROR" || error.code === "COMMON_VALIDATION_FAILED" ? problemMessage(error, fallback) : fallback;
}

const STALE = new Set(["COMMON_VERSION_CONFLICT", "SALES_HELD_NOT_HELD", "SALES_HELD_NOT_FOUND"]);
/** The bill changed under the person: the dialog offers to close and the list reloads. */
export const isHeldStale = (error: unknown) => isApiError(error) && STALE.has(error.code);
