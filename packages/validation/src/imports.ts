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
