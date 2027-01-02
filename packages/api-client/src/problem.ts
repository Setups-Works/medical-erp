/**
 * Problem Details → what the person sees, the same words on the web and the phone. marunthagam-api `detail` texts are written for
 * users (MarunthagamException messages), so they are shown as they are; raw codes never are (DESIGN_LANGUAGE §10).
 */
import { type ApiError, isApiError } from "./client";

const FIX_FIELDS = "Some details need a fix. Check the highlighted fields.";

const FALLBACK: Record<string, string> = {
  COMMON_VALIDATION_FAILED: FIX_FIELDS,
  NETWORK_ERROR: "Can't reach Marunthagam. Check the internet connection and try again.",
  HTTP_400: FIX_FIELDS,
  HTTP_401: "Your session has ended. Please sign in again.",
  HTTP_403: "You don't have permission to do this.",
  HTTP_404: "This isn't available yet.",
  HTTP_429: "Too many attempts. Wait a minute and try again.",
  HTTP_500: "Something went wrong on our side. Try again in a moment.",
};

export function problemMessage(error: unknown, fallback = "Couldn't save. Try again."): string {
  if (!isApiError(error)) return fallback;
  if (error.code && !(error.code in FALLBACK) && !error.code.startsWith("HTTP_") && error.detail) return error.detail;
  return FALLBACK[error.code] ?? (error.status >= 500 ? FALLBACK.HTTP_500! : error.detail && error.status < 500 ? error.detail : fallback);
}

/**
 * Puts API errors next to their fields: `errors[]` from Problem Details, plus known codes that belong to one
 * field (e.g. TENANCY_GSTIN_STATE_MISMATCH → stateCode). Returns the message for the form-level callout when the
 * error isn't tied to a field. `setError` is the one of React Hook Form.
 */
export function applyApiError<F extends string>(
  error: unknown,
  setError: (field: F, error: { type: string; message: string }) => void,
  codeToField: Partial<Record<string, F>> = {},
): string | null {
  if (!isApiError(error)) return problemMessage(error);
  const e: ApiError = error;
  let placed = false;
  for (const fe of e.fieldErrors) {
    setError(fe.field as F, { type: "server", message: fe.message ?? "Check this field." });
    placed = true;
  }
  const field = codeToField[e.code];
  if (field) {
    setError(field, { type: "server", message: problemMessage(e) });
    return null;
  }
  return placed ? FIX_FIELDS : problemMessage(e);
}
