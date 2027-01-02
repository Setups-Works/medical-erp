import { api } from "@/lib/client";
import type { QaRequest } from "@/lib/qa-cases";
import type { Attachment, Draft, Reply } from "@/lib/qa-send";

/** Runs one check of an endpoint: sends what the check asks for and compares the answer with what should happen. */
export type Outcome = { good: boolean; summary: string; replies: Reply[]; sent: string };
type As = "A" | "B" | "none";

/** Checks the Hub can send by itself. "no-permission" needs a staff member without the permission, so a person does it. */
export const RUNNABLE = new Set(["ok", "no-token", "other-business", "missing", "repeat", "old-version"]);

export async function runCheck(key: string, spec: QaRequest, caseId: string, draft: Draft, file?: Attachment): Promise<Outcome> {
  const call = (as: As, d: Draft) => api<Reply>("/api/qa/send", { method: "POST", json: { key, as, path: d.path, query: d.query, headers: d.headers, body: d.body, file } });
  const place = `${spec.method} ${spec.path.replace(/\{([^}]+)\}/g, (_, n: string) => draft.path[n] || `{${n}}`)}`;
  const one = (r: Reply, want: string[], as: string): Outcome => {
    const good = want.includes(String(r.status));
    return { good, summary: `Status ${r.status}, expected ${want.join(" or ")}.`, replies: [r], sent: `${place} ${as}` };
  };
  const a = "as business A";
  switch (caseId) {
    case "no-token":
      return one(await call("none", draft), ["401"], "without signing in");
    case "other-business":
      return one(await call("B", draft), ["404"], "as business B");
    case "missing":
      return one(await call("A", { ...draft, body: "{}" }), ["400", "422"], `${a}, with an empty body`);
    case "old-version":
      return one(await call("A", { ...draft, headers: { ...draft.headers, "If-Match": '"999999"' } }), ["409", "412"], `${a}, with a wrong version`);
    case "repeat": {
      const same = { ...draft, headers: { ...draft.headers, "Idempotency-Key": crypto.randomUUID() } };
      const first = await call("A", same);
      const second = await call("A", same);
      const worked = first.status < 300;
      const good = worked && second.status < 300 && first.body === second.body;
      return { good, summary: !worked ? `The first request was refused with status ${first.status}, so repeating it proves nothing.` : good ? "Both answers are the same." : `The answers differ: status ${first.status}, then ${second.status}.`, replies: [first, second], sent: `${place} ${a}, twice` };
    }
    default:
      return one(await call(spec.open ? "none" : "A", draft), spec.ok, spec.open ? "" : a);
  }
}

/** The first of two equal requests is the plain check too, so one record is made instead of two. */
export const firstOf = (o: Outcome, spec: QaRequest): Outcome => {
  const r = o.replies[0];
  return { good: spec.ok.includes(String(r.status)), summary: `Status ${r.status}, expected ${spec.ok.join(" or ")}.`, replies: [r], sent: o.sent.replace(", twice", "") };
};

/** After a change, the next send needs a new key, a new name and the record's new version. */
export function nextDraft(d: Draft, r: Reply): Draft {
  const headers = { ...d.headers };
  if ("Idempotency-Key" in headers) headers["Idempotency-Key"] = crypto.randomUUID();
  if ("If-Match" in headers && r.status < 300) {
    try {
      const { version } = JSON.parse(r.body) as { version?: number };
      if (version !== undefined) headers["If-Match"] = `"${version}"`;
    } catch {
      // no version in the answer: the tester can press Fill in again
    }
  }
  // Names and codes the Hub made up are used now, so the next record gets new ones
  const stamp = Date.now().toString(36).slice(-6).toUpperCase();
  const body = d.body.replace(/\bQA test [0-9A-Z]{6}\b/g, `QA test ${stamp}`).replace(/"Q[0-9A-Z]{6}"/g, `"Q${stamp}"`);
  return { ...d, headers, body: r.status < 300 ? body : d.body };
}

/** JSON answers laid out to read; anything else as it came. */
export function pretty(body: string): string {
  try {
    return JSON.stringify(JSON.parse(body), null, 2);
  } catch {
    return body || "(empty answer)";
  }
}

/** First words of a bug report, so the tester only adds what is special about it. */
export const bugText = (o: Outcome) => `${o.summary}\n${o.sent}\nAnswer: ${o.replies[o.replies.length - 1].body.slice(0, 600) || "(empty)"}`;

export const readFile = (f: File) =>
  new Promise<Attachment>((resolve, reject) => {
    const r = new FileReader();
    r.onload = () => resolve({ name: f.name, type: f.type || "application/octet-stream", data: String(r.result).split(",")[1] ?? "" });
    r.onerror = () => reject(new Error("Couldn’t read that file."));
    r.readAsDataURL(f);
  });
