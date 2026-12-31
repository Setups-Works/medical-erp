import { sign } from "./signature.ts";
import type { GatewayEvent } from "./types.ts";

const WAITS = [0, 2_000, 10_000];

/** Tells marunthagam-api what happened. Events of one session stay in order. */
export function apiReporter(apiUrl: string, secret: string, onError: (message: string) => void) {
  const chains = new Map<string, Promise<void>>();

  async function post(sessionId: string, event: GatewayEvent): Promise<void> {
    const body = JSON.stringify({ events: [event] });
    for (const wait of WAITS) {
      if (wait) await new Promise((r) => setTimeout(r, wait));
      const timestamp = String(Date.now());
      try {
        const answer = await fetch(`${apiUrl}/api/v1/public/whatsapp-gateway/${sessionId}`, {
          method: "POST",
          headers: { "content-type": "application/json", "x-meno-timestamp": timestamp, "x-meno-signature": sign(secret, timestamp, body) },
          body,
          signal: AbortSignal.timeout(10_000),
        });
        if (answer.ok) return;
        if (answer.status < 500) break;
      } catch {
        // The API may be restarting: try again.
      }
    }
    onError(`A ${event.type} report could not be delivered to marunthagam-api.`);
  }

  return (sessionId: string, event: GatewayEvent): void => {
    const next = (chains.get(sessionId) ?? Promise.resolve()).then(() => post(sessionId, event));
    chains.set(sessionId, next);
  };
}
