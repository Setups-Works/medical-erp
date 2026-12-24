import assert from "node:assert/strict";
import { mkdtemp, readdir, readFile } from "node:fs/promises";
import type { AddressInfo } from "node:net";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { test } from "node:test";
import { EncryptedStore } from "../src/authStore.ts";
import { gatewayServer } from "../src/server.ts";
import type { Gateway, SessionStatus } from "../src/types.ts";

const plain = { replacer: (_: string, v: unknown) => v, reviver: (_: string, v: unknown) => v };

test("session keys are unreadable on disk and need the same key", async () => {
  const dir = await mkdtemp(join(tmpdir(), "wa-"));
  const store = new EncryptedStore(dir, Buffer.alloc(32, 1), plain);
  await store.write("creds", { secret: "do-not-leak" });
  const [file = ""] = await readdir(dir);
  assert.ok(!(await readFile(join(dir, file))).includes("do-not-leak"));
  assert.deepEqual(await store.read("creds"), { secret: "do-not-leak" });
  await assert.rejects(new EncryptedStore(dir, Buffer.alloc(32, 2), plain).read("creds"));
  assert.equal(await store.read("missing"), null);
});

test("the server refuses callers without the secret and bad messages", async () => {
  const status: SessionStatus = { state: "CONNECTED", qr: null, phone: "919800000000" };
  const sent: string[] = [];
  const gateway: Gateway = {
    start: async () => status,
    status: () => status,
    logout: async () => undefined,
    send: async (_id, to, _text, document) => {
      sent.push(document ? `${to} ${document.fileName}` : to);
      return { messageId: "m1" };
    },
    media: async () => ({ contentType: "image/png", bytes: Buffer.from("x") }),
  };
  const server = gatewayServer(gateway, "s".repeat(32), () => undefined).listen(0);
  const url = `http://127.0.0.1:${(server.address() as AddressInfo).port}/sessions/11111111-1111-1111-1111-111111111111`;
  const auth = { authorization: `Bearer ${"s".repeat(32)}` };
  try {
    assert.equal((await fetch(url)).status, 401);
    assert.equal((await fetch(url, { headers: auth })).status, 200);
    const post = (body: unknown) => fetch(`${url}/messages`, { method: "POST", headers: auth, body: JSON.stringify(body) });
    assert.equal((await post({ to: "abc", text: "hi" })).status, 400);
    assert.equal((await post({ to: "919876543210", text: "hi" })).status, 202);
    const pdf = { fileName: "Bill-INV-1.pdf", data: Buffer.from("%PDF-1.6 test").toString("base64") };
    assert.equal((await post({ to: "919876543210", text: "hi", document: pdf })).status, 202);
    assert.equal((await post({ to: "919876543210", text: "hi", document: { ...pdf, data: "aGVsbG8=" } })).status, 400);
    assert.equal((await post({ to: "919876543210", text: "hi", document: { ...pdf, fileName: "../x.exe" } })).status, 400);
    assert.deepEqual(sent, ["919876543210", "919876543210 Bill-INV-1.pdf"]);
  } finally {
    server.close();
  }
});
