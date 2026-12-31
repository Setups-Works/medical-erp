import { isApiError } from "@marunthagam/api-client";
import type { Tint } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";

export const EWAY_VIEW = "sales.eway.view";
export const EWAY_MANAGE = "sales.eway.manage";

/** The honest list of what this page does not do (shown as a note). */
export const EWAY_NOTE =
  "Marunthagam prepares the data and the portal's upload file. You generate, extend or cancel the e-way bill on the e-way bill portal, then record its number here. State-specific limits and goods exempt under Rule 138 are not checked.";

export function ewayStatus(status: string | undefined): { label: string; tint: Tint } {
  switch (status) {
    case "TO_PREPARE":
      return { label: "To prepare", tint: "amber" };
    case "PREPARED":
      return { label: "Prepared", tint: "blue" };
    case "GENERATED":
      return { label: "Generated", tint: "green" };
    case "CANCELLED":
      return { label: "Cancelled", tint: "red" };
    default:
      return { label: status ?? "Unknown", tint: "slate" };
  }
}

/** A version conflict or a bill that has moved on: the dialog offers a reload instead of a retry. */
export const isStale = (e: unknown) => isApiError(e) && (e.code === "COMMON_VERSION_CONFLICT" || e.code === "EWAY_NOT_PREPARED");

export function ewayError(e: unknown, fallback: string): string {
  if (isApiError(e) && e.status === 428) return "Reload the bill and try again.";
  return problemMessage(e, fallback);
}

/** The server's field errors, by code, so the message lands under the right input. */
export const EWAY_FIELD: Record<string, string> = {
  EWAY_MODE_INVALID: "transportMode",
  EWAY_VEHICLE_TYPE_INVALID: "vehicleType",
  EWAY_VEHICLE_INVALID: "vehicleNo",
  EWAY_TRANSPORTER_GSTIN_INVALID: "transporterGstin",
  EWAY_TRANSPORTER_NAME_INVALID: "transporterName",
  EWAY_TRANS_DOC_INVALID: "transDocNo",
  EWAY_TRANS_DOC_DATE_INVALID: "transDocDate",
  EWAY_DISTANCE_INVALID: "distanceKm",
  EWAY_NUMBER_INVALID: "ewbNo",
  EWAY_GENERATED_DATE_INVALID: "generatedOn",
  EWAY_VALID_UNTIL_INVALID: "validUntil",
  EWAY_REASON_INVALID: "reason",
};
