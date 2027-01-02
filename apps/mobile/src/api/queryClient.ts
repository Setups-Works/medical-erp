import { isApiError, isNoAnswerStatus } from "@marunthagam/api-client";
import { QueryClient } from "@tanstack/react-query";
import { session } from "./session";

/** One more try when the server gave no answer. A refusal (4xx) is final, so it is never repeated. */
export const retryOnce = (failures: number, error: unknown) =>
  failures < 1 && isApiError(error) && isNoAnswerStatus(error.status);

/** Another person, or nobody: nothing the person before has seen may stay, however their session ended. */
let person = session.get().person?.id;
session.subscribe(() => {
  const now = session.get().person?.id;
  if (now !== person) queryClient.clear();
  person = now;
});

export const queryClient = new QueryClient({
  defaultOptions: {
    queries: { retry: retryOnce, staleTime: 30_000 },
    // A write is never repeated by itself. What may wait goes through the outbox (src/offline), which repeats it with the same id.
    mutations: { retry: false },
  },
});
