import type { Tint } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";

/** Row outcome as the API sends it → label and badge tint. */
export function outcomeView(outcome: string | undefined, document = "challan"): { label: string; tint: Tint } {
  switch (outcome) {
    case "MATCH":
      return { label: "Matches", tint: "green" };
    case "SHORT":
      return { label: "Short", tint: "amber" };
    case "OVER":
      return { label: "Too many", tint: "red" };
    case "UNEXPECTED":
      return { label: `Not on ${document}`, tint: "red" };
    default:
      return { label: outcome ?? "Unknown", tint: "slate" };
  }
}

/** The API's messages are written for people (a code it doesn't know falls back to the sentence given). */
export const checkErrorMessage = (error: unknown, fallback: string): string => problemMessage(error, fallback);
