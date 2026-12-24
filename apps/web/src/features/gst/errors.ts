import { isApiError } from "@marunthagam/api-client";
import type { FieldValues, Path, UseFormSetError } from "react-hook-form";
import { applyApiError, problemMessage } from "@/lib/problem";
import { problemField } from "./utils";

export const CONFLICT_MESSAGE = "Someone else changed this just now. The list has been refreshed; close this form and try again.";

/**
 * Puts a TAX_… error where it belongs. The API names the field on shape and date problems (`field` on the problem), so
 * those show under that field; overlaps and duplicates belong to the whole period and come back as the form message.
 */
export function applyGstError<T extends FieldValues>(error: unknown, setError: UseFormSetError<T>, fields: readonly Path<T>[]): string | null {
  if (isApiError(error) && error.code === "COMMON_VERSION_CONFLICT") return CONFLICT_MESSAGE;
  const field = problemField(error, fields);
  if (field) {
    setError(field, { type: "server", message: problemMessage(error) });
    return null;
  }
  return applyApiError(error, setError);
}
