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
