/** What the desktop app asks this browser to do with a passkey (SEC-13). Pure, so it is unit-tested. */
export type DesktopQuestion = { kind: "get" | "create"; port: number; state: string; options: Record<string, unknown> };

const fromB64 = (text: string) => new TextDecoder().decode(Uint8Array.from(atob(text.replace(/-/g, "+").replace(/_/g, "/")), (c) => c.charCodeAt(0)));
const toB64 = (text: string) => btoa(String.fromCharCode(...new TextEncoder().encode(text))).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");

export function readQuestion(hash: string): DesktopQuestion | null {
  try {
    const q = JSON.parse(fromB64(hash.replace(/^#/, ""))) as Partial<DesktopQuestion> | null;
    if (!q || (q.kind !== "get" && q.kind !== "create") || !q.options || typeof q.options !== "object") return null;
    if (!Number.isInteger(q.port) || q.port! < 1024 || q.port! > 65535 || typeof q.state !== "string" || !/^[A-Za-z0-9_-]{20,64}$/.test(q.state)) return null;
    return q as DesktopQuestion;
  } catch {
    return null;
  }
}

/** Always this computer, whatever the link said: the answer can't be sent to whoever made the link. */
export function answerAddress(q: DesktopQuestion, answer: Record<string, string> | null): string {
  const params = new URLSearchParams({ state: q.state, ...(answer ? { answer: toB64(JSON.stringify(answer)) } : { cancelled: "1" }) });
  return `http://127.0.0.1:${q.port}/passkey?${params}`;
}
