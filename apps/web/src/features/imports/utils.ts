import { format, parseISO } from "date-fns";
import { formatFileSize, type Tint } from "@marunthagam/ui";
import { isApiError, type ImportJobView, type ImportTypeView } from "@marunthagam/api-client";
import { problemMessage } from "@/lib/problem";

export type JobStatus = ImportJobView["status"];
export type RowStatus = "VALID" | "ERROR" | "CREATED";

/** The value the status filter uses for "any status" (Radix Select can't hold an empty value). */
export const ANY = "ANY";
export const JOB_PAGE_SIZE = 20;
export const ROW_PAGE_SIZE = 50;
/** File kinds the API accepts (it checks the content itself); the types' own size and row limits come from GET /types. */
export const ACCEPT = ".csv,.xlsx";
export const POLL_MS = 1500;

/** The job states, in the order the flow runs; the labels are what the person reads. */
export const JOB_STATUSES: { value: JobStatus; label: string; tint: Tint; hint: string }[] = [
  { value: "UPLOADED", label: "Uploaded", tint: "slate", hint: "Waiting to be checked." },
  { value: "VALIDATING", label: "Checking", tint: "blue", hint: "Checking every row. Nothing is added yet." },
  { value: "VALIDATED", label: "Ready to import", tint: "amber", hint: "Checked. Review the rows, then import the valid ones." },
  { value: "COMMITTING", label: "Importing", tint: "blue", hint: "Adding the valid rows." },
  { value: "COMPLETED", label: "Imported", tint: "green", hint: "The valid rows were added." },
  { value: "FAILED", label: "Failed", tint: "red", hint: "" },
  { value: "DISCARDED", label: "Discarded", tint: "slate", hint: "Given up. Nothing was added." },
];

export const statusMeta = (status: JobStatus) => JOB_STATUSES.find((s) => s.value === status) ?? JOB_STATUSES[0]!;

/** A worker is on the job: keep asking until it settles. */
export const isWorking = (status: JobStatus | undefined): boolean => status === "UPLOADED" || status === "VALIDATING" || status === "COMMITTING";

/** TanStack `refetchInterval` for one job: poll while it is being checked or imported, stop otherwise. */
export const pollWhileWorking = (job: ImportJobView | undefined): number | false => (isWorking(job?.status) ? POLL_MS : false);

/** Same for the jobs list: poll while any job on the page is still moving. */
export const pollListWhileWorking = (items: ImportJobView[] | undefined): number | false => (items?.some((j) => isWorking(j.status)) ? POLL_MS * 2 : false);

/** What the buttons on a job offer (the API checks again and answers 409 when the state moved on). */
export const canApprove = (job: ImportJobView) => job.status === "VALIDATED" && job.validRows > 0;
export const canDiscard = (job: ImportJobView) => job.status === "UPLOADED" || job.status === "VALIDATED" || job.status === "FAILED";
export const canRerun = (job: ImportJobView) => job.status === "VALIDATED" || job.status === "COMPLETED" || job.status === "FAILED" || job.status === "DISCARDED";
export const hasErrorRows = (job: ImportJobView) => job.errorRows > 0;

/** The type to show: the one asked for in the address when it exists, else the first the person may use, else the first. */
export function resolveType(types: ImportTypeView[] | undefined, requested: string | null): ImportTypeView | undefined {
  if (!types || types.length === 0) return undefined;
  return types.find((t) => t.type === requested) ?? types.find((t) => t.allowed) ?? types[0];
}

/** Why a file can't be sent, from the limits GET /types gave, or null when it can. The API still checks the content. */
export function fileProblem(file: { name: string; size: number }, type: Pick<ImportTypeView, "maxFileBytes" | "label">): string | null {
  const ext = file.name.toLowerCase().match(/\.[a-z0-9]+$/)?.[0] ?? "";
  if (!ACCEPT.split(",").includes(ext)) return "Choose a CSV or Excel (.xlsx) file.";
  if (file.size === 0) return "This file is empty.";
  if (file.size > type.maxFileBytes) return `This file is ${formatFileSize(file.size)}. The limit is ${formatFileSize(type.maxFileBytes)}. Split it into smaller files.`;
  return null;
}

/** First file out of a drop or a picker, or null. */
export const firstFile = (files: FileList | null | undefined): File | null => files?.item(0) ?? null;

const MESSAGES: Record<string, string> = {
  IMPORTS_COLUMNS_MISSING: "The file is missing a required column. Download the template and use its column names.",
  IMPORTS_COLUMN_DUPLICATED: "A column appears twice in the file. Keep each column once.",
  IMPORTS_TOO_MANY_ROWS: "This file has more rows than one import allows. Split it into smaller files.",
  IMPORTS_FILE_EMPTY: "This file has no rows to import.",
  IMPORTS_FILE_UNREADABLE: "We couldn't read this file. Save it as CSV (UTF-8) or Excel (.xlsx) and try again.",
  FILES_TOO_LARGE: "This file is too large. Split it into smaller files.",
  FILES_TYPE_NOT_ALLOWED: "Choose a CSV or Excel (.xlsx) file.",
  IMPORTS_STATE_CONFLICT: "This import has already moved on. Reload to see where it is now.",
  IMPORTS_NO_VALID_ROWS: "There are no valid rows to import. Fix the errors and upload the file again.",
  IMPORTS_BUSY: "Many imports are running right now. Wait a minute and try again.",
  IMPORTS_JOB_NOT_FOUND: "We couldn't find this import.",
  COMMON_VERSION_CONFLICT: "Someone else changed this import. Reload to see the latest, then try again.",
  COMMON_PRECONDITION_REQUIRED: "Reload the page and try again.",
};

/** Problem Details → friendly words; the API's own text is used when it has one and we have none. */
export function importMessage(error: unknown, fallback: string): string {
  if (isApiError(error)) {
    const own = MESSAGES[error.code];
    if (own) return own;
  }
  return problemMessage(error, fallback);
}

/** The job's version moved (409 version conflict or state conflict): the screen offers Reload instead of a blind retry. */
export const isStale = (error: unknown): boolean => isApiError(error) && (error.code === "COMMON_VERSION_CONFLICT" || error.code === "IMPORTS_STATE_CONFLICT");

/** "120 rows · 118 ready · 2 with errors" for a job's counts. */
export function countsText(job: Pick<ImportJobView, "totalRows" | "validRows" | "errorRows" | "createdRows" | "status">): string {
  const rows = `${job.totalRows} ${job.totalRows === 1 ? "row" : "rows"}`;
  if (job.status === "UPLOADED" || job.status === "VALIDATING") return rows;
  const parts = [rows, `${job.validRows} ready`, `${job.errorRows} with errors`];
  if (job.status === "COMPLETED") parts.push(`${job.createdRows} added`);
  return parts.join(" · ");
}

/** 29 Nov 2026 · 02:15 pm (DESIGN_LANGUAGE §8). */
export function formatDateTime(iso: string | null | undefined): string {
  if (!iso) return "";
  return format(parseISO(iso), "dd MMM yyyy · hh:mm a").replace(/AM$/, "am").replace(/PM$/, "pm");
}

/** "medicines.csv" → "medicines-errors.csv" for the file of error rows. */
export function errorFileName(originalName: string): string {
  const base = originalName.replace(/\.[^.]+$/, "") || "import";
  return `${base}-errors.csv`;
}

/** A row's values as "Label: value" pairs in the type's column order; columns the file left empty are skipped. */
export function valuePairs(values: Record<string, string>, columns: { key?: string; label?: string }[] | undefined): { key: string; label: string; value: string }[] {
  const known = new Set((columns ?? []).map((c) => c.key));
  const ordered = [...(columns ?? []).map((c) => ({ key: c.key ?? "", label: c.label ?? c.key ?? "" })), ...Object.keys(values).filter((k) => !known.has(k)).map((k) => ({ key: k, label: k }))];
  return ordered.flatMap((c) => (values[c.key] ? [{ key: c.key, label: c.label, value: values[c.key]! }] : []));
}

/** The tab a job opens on: its errors when it has any, else every row. */
export const defaultRowTab = (job: ImportJobView): "ALL" | RowStatus => (job.errorRows > 0 ? "ERROR" : job.status === "COMPLETED" && job.createdRows > 0 ? "CREATED" : "ALL");

/** Saves text as a file in the browser (CSV from the API). The byte order mark is put back so Excel reads UTF-8. */
export function saveTextFile(name: string, text: string): void {
  const url = URL.createObjectURL(new Blob(["﻿", text], { type: "text/csv;charset=utf-8" }));
  const a = document.createElement("a");
  a.href = url;
  a.download = name;
  document.body.appendChild(a);
  a.click();
  a.remove();
  URL.revokeObjectURL(url);
}

export const IMPORT_HREF = "/admin/imports/";
/** Address of the centre for a type, optionally with one job open. */
export const importHref = (type?: string, job?: string): string => {
  const qs = new URLSearchParams();
  if (type) qs.set("type", type);
  if (job) qs.set("job", job);
  const s = qs.toString();
  return s ? `${IMPORT_HREF}?${s}` : IMPORT_HREF;
};

/** The order a pharmacy should bring things in (ONBOARDING.md step 10): masters, stock, outstanding bills, balances. Unknown types come last. */
const IMPORT_ORDER = ["items", "suppliers", "customers", "opening_stock", "opening_bills", "opening_balances", "ledger_openings"];
export const inImportOrder = <T extends { type?: string }>(types: T[]): T[] => {
  const rank = (code = "") => (IMPORT_ORDER.includes(code) ? IMPORT_ORDER.indexOf(code) : IMPORT_ORDER.length);
  return [...types].sort((a, b) => rank(a.type) - rank(b.type));
};
