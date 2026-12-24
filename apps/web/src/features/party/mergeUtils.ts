import { isApiError } from "@marunthagam/api-client";
import { customerHref, supplierHref } from "./utils";

/** Search starts at 2 letters, like the API (PARTY_SEARCH_TOO_SHORT). */
export const MIN_SEARCH = 2;

/** Where the merge screen lives. */
export const PARTY_MERGE_HREF = "/masters/parties/merge/";

/** The three kinds the API merges within (`kind` of GET /parties/merge/candidates). The words are labels only. */
export const MERGE_KINDS = [
  { kind: "SUPPLIER", label: "Suppliers", one: "supplier" },
  { kind: "CUSTOMER", label: "Customers", one: "customer" },
  { kind: "RETAILER", label: "Retailers", one: "retailer" },
] as const;
export type MergeKind = (typeof MERGE_KINDS)[number]["kind"];

export const kindWord = (kind: string): string => MERGE_KINDS.find((k) => k.kind === kind)?.one ?? "party";

/** What to send as `q`: trimmed, single spaces, nothing until it is long enough (the API answers 400 below 2). */
export function partySearchTerm(raw: string): string | undefined {
  const t = raw.trim().replace(/\s+/g, " ");
  return t.length >= MIN_SEARCH ? t : undefined;
}

/** "SUP-001 · Chennai · GSTIN 33…": the few identifying facts of one party, whichever are known. */
export function partyFacts(p: { code?: string; city?: string; gstin?: string }): string {
  return [p.code, p.city, p.gstin ? `GSTIN ${p.gstin}` : undefined].filter(Boolean).join(" · ");
}

/** "SUP-001 Sample Distributors", or just the name when there is no code yet. */
export const partyLabel = (p: { code?: string; name?: string }): string => [p.code, p.name].filter(Boolean).join(" ");

/** The survivor's details page: retailers are customers there. */
export const survivorHref = (kind: string | undefined, id: string): string => (kind === "SUPPLIER" ? supplierHref(id) : customerHref(id));

/** Merge needs a preview, and the owner's tick when both GSTINs differ. */
export const canMerge = (preview: { gstinDiffers?: boolean } | undefined, confirmed: boolean): boolean => Boolean(preview) && (!preview?.gstinDiffers || confirmed);

/** The line shown for one linked-record row. Rows that stay (contacts, addresses, bank account, health notes) are not moved. */
export function linkNote(link: { moves?: boolean; mergeCount?: number }): string {
  if (!link.mergeCount) return "Nothing to move";
  return link.moves ? "Moves to the party you keep" : "Stays on the retired record";
}

export type MergeProblem = { message: string; reload: boolean; denied: boolean; needsGstin: boolean };

const MERGE_FAILED = "Couldn’t merge the parties.";

/** The API's merge answers in words (never the raw code). Document clashes arrive user-ready, so their text is kept. */
export function mergeProblem(error: unknown): MergeProblem {
  const base: MergeProblem = { message: MERGE_FAILED, reload: false, denied: false, needsGstin: false };
  if (!isApiError(error)) return base;
  if (error.status === 403) return { ...base, denied: true, message: "You don’t have permission to merge parties. Ask the business owner if you need it." };
  switch (error.code) {
    case "PARTY_NOT_FOUND":
      return { ...base, message: "One of these parties doesn’t exist any more. Choose them again." };
    case "COMMON_VERSION_CONFLICT":
      return { ...base, reload: true, message: "Someone changed one of these parties just now. Reload to see the latest, check them again and then merge." };
    case "PARTY_MERGE_SAME":
      return { ...base, message: "Pick two different parties to merge." };
    case "PARTY_MERGE_KIND_MISMATCH":
      return { ...base, message: "These two are not the same kind of party. A supplier, a customer and a retailer can only be merged with their own kind." };
    case "PARTY_MERGE_ALREADY_MERGED":
      return { ...base, message: "One of these parties was already merged into another, so it can’t be merged again." };
    case "PARTY_MERGE_INACTIVE":
      return { ...base, message: "Both parties must be active to be merged." };
    case "PARTY_MERGE_GSTIN_MISMATCH":
      return { ...base, needsGstin: true, message: "The two GSTINs differ. Tick the box to confirm these are the same business, then merge." };
    case "PARTY_MERGE_DOCUMENT_CLASH":
      return { ...base, message: error.detail ?? "Both suppliers booked the same supplier invoice number in one financial year, so their records can’t be put together. Correct one of them first." };
    case "COMMON_VALIDATION_FAILED":
      return { ...base, message: error.fieldErrors[0]?.message ?? "Choose the two parties again, then merge." };
    default:
      return error.status >= 500 || !error.detail ? base : { ...base, message: error.detail };
  }
}
