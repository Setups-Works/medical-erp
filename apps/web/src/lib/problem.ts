/** Problem Details → what the person sees. The words live in `@marunthagam/api-client`, because the phone app shows the same. */
import { applyApiError as place } from "@marunthagam/api-client";
import type { FieldValues, Path, UseFormSetError } from "react-hook-form";

export { problemMessage } from "@marunthagam/api-client";

/** Puts API errors next to their fields and returns the message for the form when the error belongs to none. */
export const applyApiError = <T extends FieldValues>(error: unknown, setError: UseFormSetError<T>, codeToField: Partial<Record<string, Path<T>>> = {}): string | null =>
  place<Path<T>>(error, (field, e) => setError(field, e), codeToField);
