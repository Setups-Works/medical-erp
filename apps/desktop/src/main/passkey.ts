import { randomBytes, timingSafeEqual } from "node:crypto";
import { createServer, type Server } from "node:http";

/**
 * Passkeys in the desktop app (SEC-13). A passkey belongs to the web app's address, and the app's own pages have none, so
 * the computer's browser asks for it on the web app's /passkey/ page and hands the answer to this process on 127.0.0.1
 * (RFC 8252, section 7.3). The page only ever sends it to the computer it is open on: a link passed to someone else gives
 * the sender nothing. The question travels after `#`, which no server sees; marunthagam-api checks every answer.
 */
export type PasskeyRequest = { kind: "get" | "create"; options: Record<string, unknown> };
export type PasskeyResult = { ok: true; answer: Record<string, string> } | { ok: false; reason: "no-web-address" | "cancelled" | "timeout" | "failed" };

const MAX_OPTIONS = 20_000;
const FIELDS = { get: ["credentialId", "clientDataJSON", "authenticatorData", "signature"], create: ["clientDataJSON", "attestationObject"] } as const;
const WAIT_MS = 180_000;

/** The page that asks is not trusted with more than this shape. */
export function parsePasskeyRequest(raw: unknown): PasskeyRequest | null {
  const r = raw && typeof raw === "object" ? (raw as Record<string, unknown>) : {};
  if (r.kind !== "get" && r.kind !== "create") return null;
  if (!r.options || typeof r.options !== "object" || Array.isArray(r.options) || JSON.stringify(r.options).length > MAX_OPTIONS) return null;
  return { kind: r.kind, options: r.options as Record<string, unknown> };
}

/** The answer's own fields, each base64url text; null when anything is missing or different. */
export function parseAnswer(kind: PasskeyRequest["kind"], raw: string | null): Record<string, string> | null {
  try {
    const v = JSON.parse(Buffer.from(raw ?? "", "base64url").toString("utf8")) as Record<string, unknown>;
    const out: Record<string, string> = {};
    for (const f of FIELDS[kind]) {
      const value = v[f];
      if (typeof value !== "string" || !/^[A-Za-z0-9_-]{1,12000}$/.test(value)) return null;
      out[f] = value;
    }
    return out;
  } catch {
    return null;
  }
}

const same = (a: string, b: string) => a.length === b.length && timingSafeEqual(Buffer.from(a), Buffer.from(b));
const page = (text: string) => `<!doctype html><meta charset="utf-8"><title>Marunthagam</title><body style="font:16px system-ui;margin:20vh auto;max-width:26rem;text-align:center"><p>${text}</p></body>`;

let current: { server: Server; finish: (r: PasskeyResult) => void } | null = null;

export const cancelPasskey = (): void => current?.finish({ ok: false, reason: "cancelled" });

/** One question at a time; `open` shows the page in the computer's browser. */
export function askPasskey(request: PasskeyRequest, webOrigin: string | null, open: (url: string) => Promise<void>, waitMs = WAIT_MS): Promise<PasskeyResult> {
  cancelPasskey();
  if (!webOrigin) return Promise.resolve({ ok: false, reason: "no-web-address" });
  const state = randomBytes(24).toString("base64url");
  return new Promise((resolve) => {
    let port = 0;
    const server = createServer((req, res) => {
      const url = new URL(req.url ?? "/", "http://127.0.0.1");
      const reply = (status: number, text: string) => res.writeHead(status, { "content-type": "text/html; charset=utf-8", "cache-control": "no-store", "referrer-policy": "no-referrer", connection: "close" }).end(page(text));
      // The Host check keeps a web page from reaching this through a name that points at 127.0.0.1.
      if (req.method !== "GET" || req.headers.host !== `127.0.0.1:${port}` || url.pathname !== "/passkey" || !same(url.searchParams.get("state") ?? "", state)) return void reply(404, "Not found.");
      if (url.searchParams.has("cancelled")) {
        reply(200, "Cancelled. Go back to Marunthagam.");
        return finish({ ok: false, reason: "cancelled" });
      }
      const answer = parseAnswer(request.kind, url.searchParams.get("answer"));
      reply(answer ? 200 : 400, answer ? "Done. Go back to Marunthagam; you can close this page." : "That didn’t work. Go back to Marunthagam and try again.");
      finish(answer ? { ok: true, answer } : { ok: false, reason: "failed" });
    });
    const timer = setTimeout(() => finish({ ok: false, reason: "timeout" }), waitMs);
    let done = false;
    const finish = (r: PasskeyResult) => {
      if (done) return;
      done = true;
      clearTimeout(timer);
      server.close();
      if (current?.server === server) current = null;
      resolve(r);
    };
    current = { server, finish };
    server.once("error", () => finish({ ok: false, reason: "failed" }));
    server.listen(0, "127.0.0.1", () => {
      port = (server.address() as { port: number }).port;
      const question = Buffer.from(JSON.stringify({ kind: request.kind, port, state, options: request.options })).toString("base64url");
      open(`${webOrigin}/passkey/#${question}`).catch(() => finish({ ok: false, reason: "failed" }));
    });
  });
}
