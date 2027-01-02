/**
 * Validation rules for Excel import template uploads (PLT-32, VALIDATION_AND_BUSINESS_RULES.md §2).
 * Mirrors ImportTemplatesService.MAX_UPLOAD_BYTES and .xlsx requirement.
 */
import { z } from "zod";

export const MAX_IMPORT_UPLOAD_BYTES = 5 * 1024 * 1024;

export function checkImportFile(file: File | undefined | null): string | null {
  if (!file) return "Choose an .xlsx Excel workbook to validate.";
  if (!file.name.toLowerCase().endsWith(".xlsx")) return "Upload an .xlsx file created from a Marunthagam import template.";
  if (file.size === 0) return "This file is empty. Fill at least one data row and try again.";
  if (file.size > MAX_IMPORT_UPLOAD_BYTES) return "Keep import workbooks under 5 MB.";
  return null;
}

export const importWorkbookUpload = z.object({
  templateCode: z.string().trim().min(1, "Pick an import template."),
  file: z
    .custom<File>((v) => typeof File !== "undefined" && v instanceof File, "Choose an .xlsx Excel workbook to validate.")
    .superRefine((file, ctx) => {
      const problem = checkImportFile(file);
      if (problem) ctx.addIssue({ code: z.ZodIssueCode.custom, message: problem });
    }),
});

export type ImportWorkbookUpload = z.infer<typeof importWorkbookUpload>;

// ---------------------------------------------------------------- the Import centre's words, shared by the web and the phone app
/** File kinds the API accepts (it checks the content itself). */
export const IMPORT_FILES = ".csv,.xlsx";

/** Why a file can't be sent, from the limits GET /types gave, or null when it can. The API still checks the content. */
export function importFileProblem(file: { name: string; size: number }, maxBytes: number, inWords: (bytes: number) => string): string | null {
  const ext = file.name.toLowerCase().match(/\.[a-z0-9]+$/)?.[0] ?? "";
  if (!IMPORT_FILES.split(",").includes(ext)) return "Choose a CSV or Excel (.xlsx) file.";
  if (file.size === 0) return "This file is empty.";
  if (file.size > maxBytes) return `This file is ${inWords(file.size)}. The limit is ${inWords(maxBytes)}. Split it into smaller files.`;
  return null;
}

/** API codes in words. */
export const IMPORT_MESSAGES: Record<string, string> = {
  IMPORTS_COLUMNS_MISSING: "The file is missing a required column. Download the template and use its column names.",
  IMPORTS_COLUMN_DUPLICATED: "A column appears twice in the file. Keep each column once.",
  IMPORTS_TOO_MANY_ROWS: "This file has more rows than one import allows. Split it into smaller files.",
  IMPORTS_FILE_EMPTY: "This file has no rows to import.",
  IMPORTS_FILE_UNREADABLE: "We couldn't read this file. Save it as CSV (UTF-8) or Excel (.xlsx) and try again.",
  FILES_TOO_LARGE: "This file is too large. Split it into smaller files.",
  FILES_TYPE_NOT_ALLOWED: "Choose a CSV or Excel (.xlsx) file.",
  IMPORTS_STATE_CONFLICT: "This import has already moved on. Open it again to see where it is now.",
  IMPORTS_NO_VALID_ROWS: "There are no valid rows to import. Fix the errors and upload the file again.",
  IMPORTS_BUSY: "Many imports are running right now. Wait a minute and try again.",
  IMPORTS_JOB_NOT_FOUND: "We couldn't find this import.",
  COMMON_VERSION_CONFLICT: "Someone else changed this import. Reload to see the latest, then try again.",
  COMMON_PRECONDITION_REQUIRED: "Reload the page and try again.",
};
