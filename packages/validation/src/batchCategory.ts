/**
 * Batch category master (IJX-03): mirrors BatchCategoryController / BatchCategoryRules in marunthagam-api. The API has the last
 * word (a taken code or name is answered there). Limits repeat the table's CHECKs; the code cannot change after it is
 * created, so the edit form has no code.
 */
import { z } from "zod";

const noControl = /^[^\u0000-\u001f\u007f]*$/;

/** Letters, digits, hyphen, underscore or slash; stored upper-case. Same pattern and message as the API. */
export const BATCH_CATEGORY_CODE_PATTERN = /^[A-Za-z0-9/_-]{1,30}$/;
export const BATCH_CATEGORY_CODE_MESSAGE = "Use 1 to 30 letters, digits, hyphens, underscores or slashes.";
export const BATCH_CATEGORY_NAME_MAX = 100;
export const BATCH_CATEGORY_DESCRIPTION_MAX = 300;

const name = z
  .string()
  .transform((v) => v.trim().replace(/\s+/g, " "))
  .refine((v) => v !== "", "Enter the category name.")
  .refine((v) => v.length <= BATCH_CATEGORY_NAME_MAX, `Use up to ${BATCH_CATEGORY_NAME_MAX} characters.`)
  .refine((v) => noControl.test(v), "Remove special characters.");

const description = z
  .string()
  .transform((v) => v.trim().replace(/\s+/g, " "))
  .refine((v) => v.length <= BATCH_CATEGORY_DESCRIPTION_MAX, `Use up to ${BATCH_CATEGORY_DESCRIPTION_MAX} characters.`)
  .refine((v) => noControl.test(v), "Remove special characters.");

/** Add: code, name and an optional description. */
export const newBatchCategoryForm = z.object({
  code: z
    .string()
    .transform((v) => v.trim().toUpperCase())
    .refine((v) => v !== "", "Enter a category code.")
    .refine((v) => v === "" || BATCH_CATEGORY_CODE_PATTERN.test(v), BATCH_CATEGORY_CODE_MESSAGE),
  name,
  description,
});
export type NewBatchCategoryForm = z.input<typeof newBatchCategoryForm>;
export type NewBatchCategoryValues = z.output<typeof newBatchCategoryForm>;

/** Edit: the name and description (the code is fixed; active has its own confirmation). */
export const batchCategoryForm = z.object({ name, description });
export type BatchCategoryForm = z.input<typeof batchCategoryForm>;
export type BatchCategoryValues = z.output<typeof batchCategoryForm>;
