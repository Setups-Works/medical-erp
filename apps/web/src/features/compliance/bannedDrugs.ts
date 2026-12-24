import type { BannedDrug, BannedDrugRequest } from "@marunthagam/api-client";
import type { BannedDrugForm, BannedDrugValues } from "@marunthagam/validation";

export const BANNED_MIN_SEARCH = 2;
export const BANNED_PAGE_SIZE = 25;

/** The three tabs of the list. ALL shows lifted entries too (the API's `status=ALL`). */
export type BannedTab = "ACTIVE" | "LIFTED" | "ALL";

/** The search as the API takes it: nothing until there are enough characters. */
export const bannedSearchTerm = (search: string) => {
  const q = search.trim();
  return q.length >= BANNED_MIN_SEARCH ? q : undefined;
};

/** Today as yyyy-MM-dd in the browser's local time: a date field is a calendar day, not an instant. */
export function todayIso(now: Date = new Date()): string {
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
}

/** A new entry starts with no kind chosen: banned vs recalled is a statutory fact the person states. */
export const bannedFormDefaults = (today: string = todayIso()): BannedDrugForm => ({
  kind: "" as never,
  title: "",
  itemId: "",
  batchNo: "",
  referenceNo: "",
  notifiedOn: today,
  sourceNote: "",
  reason: "",
});

/** Empty text is left out: the API stores it as not given. A batch is sent for a recall only. */
export function formToBannedRequest(v: BannedDrugValues): BannedDrugRequest {
  const given = (s: string) => s || undefined;
  return {
    kind: v.kind,
    title: v.title,
    itemId: given(v.itemId),
    batchNo: v.kind === "RECALLED" ? given(v.batchNo) : undefined,
    referenceNo: v.referenceNo,
    notifiedOn: v.notifiedOn,
    sourceNote: given(v.sourceNote),
    reason: given(v.reason),
  };
}

export const isLifted = (e: BannedDrug) => e.status === "LIFTED";

/** "Test Syrup · batch RB-7", or what the entry is linked to, or that it is not linked. */
export function targetText(e: BannedDrug): string {
  const medicine = e.itemName ?? null;
  const batch = e.batchNo ? `Batch ${e.batchNo}` : e.kind === "RECALLED" ? "Every batch" : null;
  return [medicine, batch].filter(Boolean).join(" · ") || "Not linked to a medicine";
}

/** Counts for the tab labels from the summary the list answers with. */
export function tabCounts(s: { activeBanned?: number; activeRecalled?: number; lifted?: number } | undefined) {
  const active = (s?.activeBanned ?? 0) + (s?.activeRecalled ?? 0);
  const lifted = s?.lifted ?? 0;
  return { ACTIVE: active, LIFTED: lifted, ALL: active + lifted } satisfies Record<BannedTab, number>;
}

/** Problem codes of this page that belong under one field of the add form. */
export const BANNED_FIELD_FOR_CODE: Record<string, keyof BannedDrugForm> = {
  COMPLIANCE_BANNED_BATCH_ONLY_FOR_RECALL: "batchNo",
  COMPLIANCE_BANNED_NOTIFIED_DATE_INVALID: "notifiedOn",
  COMPLIANCE_BANNED_ITEM_NOT_FOUND: "itemId",
  COMPLIANCE_BANNED_DUPLICATE: "title",
};

export const BANNED_VERSION_CONFLICT_TEXT = "Someone else changed this entry. The list has been refreshed; close this and try again.";
