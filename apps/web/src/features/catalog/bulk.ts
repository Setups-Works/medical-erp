import { format, parseISO } from "date-fns";
import type { Tint } from "@marunthagam/ui";
import { isApiError, type Body, type Response } from "@marunthagam/api-client";
import { BULK_ITEM_FIELDS, type BulkItemFieldKey, type BulkUpdateForm } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import { ANY, NO_SCHEDULE } from "./utils";

// Types come from the generated client, never hand-written (AGENTS.md rule 9).
export type BulkPreviewRequest = Body<"/api/v1/bulk-updates/preview", "post">;
export type BulkPreview = Response<"/api/v1/bulk-updates/preview", "post">;
export type BulkJob = Response<"/api/v1/bulk-updates", "post">;
export type BulkSample = NonNullable<BulkPreview["sample"]>[number];

export const BULK_PAGE_SIZE = 20;
/** The entity the page works on; parties follow when the party masters are built (the API says BULK_ENTITY_NOT_SUPPORTED until then). */
export const BULK_ENTITY = "ITEM";

/** Labels of the fields the API's allow-list names; a key the API sends that is not here is shown as it is. */
export const FIELD_LABELS: Record<BulkItemFieldKey, string> = { hsnCode: "HSN code", brand: "Brand", dosageForm: "Dosage form", category: "Category", maxDiscountPct: "Maximum discount %" };
export const fieldLabel = (key: string): string => FIELD_LABELS[key as BulkItemFieldKey] ?? key;
export { BULK_ITEM_FIELDS };

/** What the "Change this" boxes and the filter hold. `changes` has a key only for a ticked field ("" = clear it). */
export const emptyBulkForm: BulkUpdateForm = { filter: { q: "", manufacturerId: ANY, dosageForm: ANY, schedule: ANY, status: "ACTIVE" }, changes: {} };

/** The filter as the API takes it: "any" and short text left out. */
export function filterFromForm(form: BulkUpdateForm): NonNullable<BulkPreviewRequest["filter"]> {
  const f = form.filter ?? {};
  const q = f.q?.trim();
  const pick = (v: string | undefined) => (v && v !== ANY ? v : undefined);
  return {
    q: q ? q : undefined,
    manufacturerId: pick(f.manufacturerId),
    dosageForm: pick(f.dosageForm),
    schedule: pick(f.schedule),
    status: f.status ?? "ACTIVE",
  };
}

/** Only ticked fields are sent; a ticked, blank field means "clear it" and goes as "". */
export function changesFromForm(form: BulkUpdateForm): Record<string, string> {
  const out: Record<string, string> = {};
  const c = form.changes ?? {};
  for (const key of BULK_ITEM_FIELDS) {
    const v = c[key];
    if (v !== undefined) out[key] = v.trim();
  }
  return out;
}

export const requestFromForm = (form: BulkUpdateForm): BulkPreviewRequest => ({ entity: BULK_ENTITY, filter: filterFromForm(form), changes: changesFromForm(form) });

/** Same request, as text: the preview belongs to exactly this selection and these changes. Any difference makes it stale. */
export const requestKey = (form: BulkUpdateForm): string => JSON.stringify(requestFromForm(form));

/** Schedule choices of the filter keep the list's "Not set yet" code (NO_SCHEDULE). */
export const NO_SCHEDULE_CODE = NO_SCHEDULE;

/** The active categories as the API names them: a sub-category as "Parent > Name". */
export const categoryChoices = (all: readonly { kind?: string; active?: boolean; name?: string; parentName?: string }[]): string[] =>
  all.filter((c) => c.kind === "CATEGORY" && c.active).map((c) => (c.parentName ? `${c.parentName} > ${c.name}` : (c.name ?? "")));

// ---------------------------------------------------------------- job status in words

export type BulkStatus = "PENDING_APPROVAL" | "APPLIED" | "REJECTED";
export const BULK_STATUSES: { value: BulkStatus; label: string; tint: Tint }[] = [
  { value: "PENDING_APPROVAL", label: "Waiting for approval", tint: "amber" },
  { value: "APPLIED", label: "Applied", tint: "green" },
  { value: "REJECTED", label: "Rejected", tint: "red" },
];
export const bulkStatusMeta = (status: string | undefined): { label: string; tint: Tint } =>
  BULK_STATUSES.find((s) => s.value === status) ?? { label: "Unknown", tint: "slate" };

// ---------------------------------------------------------------- wording

/** "medicine" / "medicines" with the count. */
export const medicineCount = (n: number): string => `${n} ${n === 1 ? "medicine" : "medicines"}`;

/** "HSN code, Brand" for the list; the order of the allow-list, unknown keys last. */
export function changedFieldsText(changes: Record<string, string> | undefined): string {
  const keys = Object.keys(changes ?? {});
  const known = BULK_ITEM_FIELDS.filter((k) => keys.includes(k)) as string[];
  return [...known, ...keys.filter((k) => !known.includes(k))].map(fieldLabel).join(", ");
}

/** What one field becomes: its new value, or "cleared" for a blank one. */
export const changeText = (key: string, value: string | undefined): string => (value && value.trim() ? `${fieldLabel(key)}: ${value}` : `${fieldLabel(key)}: cleared`);

/** A before or after value in the sample table. */
export const shownValue = (v: string | null | undefined): string => (v && v.trim() ? v : "Not set");

/** The keys a sample row changes, in the allow-list order. */
export function sampleKeys(row: BulkSample): string[] {
  const keys = [...new Set([...Object.keys(row.after ?? {}), ...Object.keys(row.before ?? {})])];
  return [...(BULK_ITEM_FIELDS.filter((k) => keys.includes(k)) as string[]), ...keys.filter((k) => !(BULK_ITEM_FIELDS as readonly string[]).includes(k))];
}

/** "12 Dec 2026 · 03:05 pm", same shape as the import centre. */
export function formatWhen(iso: string | null | undefined): string {
  if (!iso) return "";
  return format(parseISO(iso), "dd MMM yyyy · hh:mm a").replace(/AM$/, "am").replace(/PM$/, "pm");
}

/** Who decided and when, for a finished job; "" for one still waiting. */
export function decidedText(job: BulkJob): string {
  if (job.status === "APPLIED") return `Approved by ${job.approvedByName ?? "an owner"}${job.approvedAt ? ` · ${formatWhen(job.approvedAt)}` : ""}`;
  if (job.status === "REJECTED") return `Rejected by ${job.rejectedByName ?? "an owner"}${job.rejectedAt ? ` · ${formatWhen(job.rejectedAt)}` : ""}`;
  return "";
}

// ---------------------------------------------------------------- who may decide

export type RowAction = "decide" | "wait-for-other" | "none";

/**
 * What a waiting row offers this person: Approve / Reject when they hold catalog.bulk.approve and did not create it,
 * "Waiting for another owner" for their own, nothing for a person who cannot approve. The API checks again.
 */
export function rowAction(job: Pick<BulkJob, "status" | "createdBy">, me: { id?: string } | null | undefined, canApprove: boolean): RowAction {
  if (job.status !== "PENDING_APPROVAL") return "none";
  if (job.createdBy && me?.id && job.createdBy === me.id) return "wait-for-other";
  return canApprove ? "decide" : "none";
}

// ---------------------------------------------------------------- errors in words

export type BulkProblem = "selection-changed" | "too-many" | "nothing-to-change" | "self-approval" | "not-pending" | "conflict" | "other";

const KIND: Record<string, BulkProblem> = {
  BULK_SELECTION_CHANGED: "selection-changed",
  BULK_TOO_MANY: "too-many",
  BULK_NOTHING_TO_CHANGE: "nothing-to-change",
  BULK_SELF_APPROVAL_NOT_ALLOWED: "self-approval",
  BULK_JOB_NOT_PENDING: "not-pending",
  COMMON_VERSION_CONFLICT: "conflict",
};

export const bulkProblemKind = (error: unknown): BulkProblem => (isApiError(error) ? (KIND[error.code] ?? "other") : "other");

const TEXT: Record<BulkProblem, string | null> = {
  "selection-changed": "The medicines changed since the preview. Preview again.",
  "too-many": "Too many medicines match. Narrow the filters and preview again.",
  "nothing-to-change": "Choose at least one field to change.",
  "self-approval": "You started this update, so another owner has to approve it.",
  "not-pending": "This update was already decided. The list is up to date now.",
  conflict: "Someone else just decided this update. The list is up to date now.",
  other: null,
};

/** The sentence to show: our wording for the codes the page knows, the API's own text for the rest. */
export function bulkMessage(error: unknown, fallback: string): string {
  const kind = bulkProblemKind(error);
  if (kind === "too-many" && isApiError(error) && error.detail) return error.detail;
  return TEXT[kind] ?? problemMessage(error, fallback);
}

/** True when the list should be read again: someone else decided the job first. */
export const shouldReload = (error: unknown): boolean => ["not-pending", "conflict"].includes(bulkProblemKind(error));

/** Field errors the API names as `changes.<field>` or `filter.<field>`, as [form path, message]. */
export function apiFieldErrors(error: unknown): { path: string; message: string }[] {
  if (!isApiError(error)) return [];
  return error.fieldErrors.map((fe) => ({ path: fe.field, message: fe.message ?? "Check this field." }));
}
