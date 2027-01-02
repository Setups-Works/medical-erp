import { isApiError } from "@marunthagam/api-client";

const FALLBACK: Record<string, string> = {
  NETWORK_ERROR: "Can't reach Marunthagam. Check the internet connection and try again.",
  COMMON_VALIDATION_FAILED: "Some details need a fix. Check the highlighted fields.",
};

/** What the person reads. The API's `detail` is written for people, so it is shown as it is; a code never is. Same words as the web. */
export function problemMessage(error: unknown, fallback: string): string {
  if (!isApiError(error)) return fallback;
  if (FALLBACK[error.code]) return FALLBACK[error.code]!;
  if (error.status >= 500) return "Something went wrong on our side. Try again in a moment.";
  return error.detail ?? fallback;
}
