import { isApiError, isNoAnswerStatus } from "@marunthagam/api-client";
import { QueryClient } from "@tanstack/react-query";

/** One more try when the server gave no answer. A refusal (4xx) is final, so it is never repeated. */
export const retryOnce = (failures: number, error: unknown) =>
  failures < 1 && isApiError(error) && isNoAnswerStatus(error.status);

export const queryClient = new QueryClient({ defaultOptions: { queries: { retry: retryOnce, staleTime: 30_000 } } });
