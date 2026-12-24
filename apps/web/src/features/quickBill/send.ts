import { isApiError, isNoAnswerStatus } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { sessionStore } from "@/lib/session";
import { isPractising } from "@/stores/practice";
import { fromEarlierDay, markQueued, queuedFor, removeQueued } from "./queue";

let running: Promise<number> | null = null;

/**
 * Sends the waiting bills of the person signed in, oldest first, each under its own Idempotency-Key. Stops while the
 * server doesn't answer. A refused bill stays with the reason; `only` sends one a person asked for, whatever its age.
 * Returns how many were saved.
 */
export function sendQueuedBills(only?: string): Promise<number> {
  running ??= (async () => {
    let sent = 0;
    // While practising, real bills wait: they must not be sent into the practice company.
    if (isPractising()) return sent;
    const bills = queuedFor(sessionStore.get()?.user).filter((b) => (only ? b.key === only : !b.problem && !fromEarlierDay(b, new Date())));
    for (const bill of bills) {
      try {
        await api.post("/api/v1/pos/bills", { body: bill.body, idempotencyKey: bill.key });
        removeQueued(bill.key);
        sent++;
      } catch (error) {
        // No answer, or signed out: the bill is as good as it was. Anything else is the server's answer about it.
        if (!isApiError(error) || isNoAnswerStatus(error.status) || error.status === 401 || error.status === 429 || error.status >= 500) break;
        markQueued(bill.key, problemMessage(error, "The server didn't accept this bill."));
      }
    }
    return sent;
  })().finally(() => {
    running = null;
  });
  return running;
}
