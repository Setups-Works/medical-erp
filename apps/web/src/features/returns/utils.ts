import type { Tint } from "@meno/ui";
import { problemMessage } from "@/lib/problem";

export const RETURNS_HREF = "/purchase/returns/";

/** Status as the API sends it → label and badge tint. Unknown statuses are shown as sent, in sentence case. */
export function returnStatus(status: string | undefined): { label: string; tint: Tint } {
  switch (status) {
    case "DRAFT":
      return { label: "Draft", tint: "slate" };
    case "POSTED":
      return { label: "Posted", tint: "green" };
    case "CANCELLED":
      return { label: "Cancelled", tint: "red" };
    default: {
      const t = (status ?? "").toLowerCase();
      return { label: t ? t.charAt(0).toUpperCase() + t.slice(1) : "Unknown", tint: "slate" };
    }
  }
}

/** The friendly sentence for a failed call (the API's Problem Details message when it sent one). */
export const returnErrorMessage = (error: unknown, fallback: string) => problemMessage(error, fallback);

export const NEW_RETURN_HREF = "/purchase/returns/new/";

/**
 * Variants of the New purchase return form, chosen by `?type=` (static export: read on the client). A variant fixes the
 * reason (by its API option code; the label always comes from the API options) and may narrow the batch picker.
 * Rules chosen by the builder, Prakalya to confirm. A `damage` variant (the breakage claim, RET-04) is one more entry here.
 */
export type ReturnMode = {
  type: string;
  /** Code of the reason in `GET /purchase-returns/options` this variant locks the form to. */
  reasonCode: string;
  title: string;
  description: string;
  /** The label shown when the API has no option with `reasonCode`. */
  reasonName: string;
  /** Only batches past their expiry date that still have stock are offered. */
  expiredOnly: boolean;
  emptyPickerText: string;
};

export const RETURN_MODES: Record<string, ReturnMode> = {
  expiry: {
    type: "expiry",
    reasonCode: "EXPIRED",
    title: "Expiry return",
    description: "Expired batches go back to the supplier. This saves a draft: stock changes and the debit note is raised when you post it.",
    reasonName: "Expired",
    expiredOnly: true,
    emptyPickerText: "No expired stock to return.",
  },
  damage: {
    type: "damage",
    reasonCode: "BREAKAGE",
    title: "Damage return",
    description: "Broken or damaged batches go back to the supplier. This saves a draft: stock changes and the debit note is raised when you post it.",
    reasonName: "Breakage",
    expiredOnly: false,
    emptyPickerText: "No stock to return.",
  },
};

/** The variant for a `type` query value; a missing or unknown value is the normal form (null). */
export const returnModeOf = (type: string | null | undefined): ReturnMode | null =>
  type && Object.prototype.hasOwnProperty.call(RETURN_MODES, type) ? (RETURN_MODES[type] ?? null) : null;

/** The API option a variant locks to, or undefined when the list does not have it. */
export const modeReason = <R extends { code?: string }>(reasons: readonly R[], mode: ReturnMode | null): R | undefined => (mode ? reasons.find((r) => r.code === mode.reasonCode) : undefined);

export const EXPIRY_REPORT_HREF = "/inventory/expiry/";
export const SUPPLIER_CLAIMS_HREF = "/purchase/claims/";
