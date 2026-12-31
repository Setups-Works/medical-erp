import { describe, expect, it } from "vitest";
import { askPasskey, cancelPasskey, parseAnswer, parsePasskeyRequest } from "../src/main/passkey";

const web = "https://web.example.test";
const given = { credentialId: "a1", clientDataJSON: "b2", authenticatorData: "c3", signature: "d4" };
const b64 = (v: unknown) => Buffer.from(JSON.stringify(v)).toString("base64url");
const question = (url: string) => JSON.parse(Buffer.from(url.split("#")[1]!, "base64url").toString()) as { kind: string; port: number; state: string; options: unknown };

describe("passkeys through the computer's browser (SEC-13)", () => {
  it("opens the web app's page and takes the answer once", async () => {
    let url = "";
    const asked = askPasskey({ kind: "get", options: { challenge: "x" } }, web, async (u) => void (url = u));
    await expect.poll(() => url).toContain(`${web}/passkey/#`);
    const q = question(url);
    expect(q).toMatchObject({ kind: "get", options: { challenge: "x" } });
    const at = `http://127.0.0.1:${q.port}`;
    expect((await fetch(`${at}/passkey?state=wrong&answer=${b64(given)}`)).status).toBe(404);
    expect((await fetch(`${at}/?state=${q.state}`)).status).toBe(404);
    expect((await fetch(`${at}/passkey?state=${q.state}&answer=${b64(given)}`)).status).toBe(200);
    expect(await asked).toEqual({ ok: true, answer: given });
    await expect(fetch(`${at}/passkey?state=${q.state}&answer=${b64(given)}`)).rejects.toThrow();
  });

  it("ends when cancelled here or there, when time is up, and without a web address", async () => {
    expect(await askPasskey({ kind: "get", options: {} }, null, async () => undefined)).toEqual({ ok: false, reason: "no-web-address" });
    const here = askPasskey({ kind: "get", options: {} }, web, async () => undefined);
    cancelPasskey();
    expect(await here).toEqual({ ok: false, reason: "cancelled" });
    const there = await askPasskey({ kind: "get", options: {} }, web, async (u) => void fetch(`http://127.0.0.1:${question(u).port}/passkey?cancelled=1&state=${question(u).state}`));
    expect(there).toEqual({ ok: false, reason: "cancelled" });
    expect(await askPasskey({ kind: "get", options: {} }, web, async () => undefined, 20)).toEqual({ ok: false, reason: "timeout" });
  });

  it("takes only the expected shapes", () => {
    expect(parsePasskeyRequest({ kind: "delete", options: {} })).toBeNull();
    expect(parsePasskeyRequest({ kind: "get", options: { a: "x".repeat(30_000) } })).toBeNull();
    expect(parseAnswer("get", b64({ ...given, extra: "x" }))).toEqual(given);
    for (const bad of [null, "%%%", b64({ ...given, signature: "<script>" }), b64({ credentialId: "a" })]) expect(parseAnswer("get", bad)).toBeNull();
    expect(parseAnswer("create", b64(given))).toBeNull();
  });
});
