import { mkdtempSync, readFileSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { afterEach, describe, expect, it } from "vitest";
import { idleLockTracker } from "../src/devices/idle";
import { parseDeviceRecord, Vault, type Keystore } from "../src/devices/vault";

const keystore: Keystore = { isEncryptionAvailable: () => true, encryptString: (s) => Buffer.from([...Buffer.from(s)].map((b) => b ^ 0x5a)), decryptString: (b) => Buffer.from([...b].map((x) => x ^ 0x5a)).toString() };
const record = { id: "0192f3a4-0000-7000-8000-000000000001", name: "Counter 1" };
const dirs: string[] = [];
const dir = () => {
  const d = mkdtempSync(join(tmpdir(), "meno-vault-"));
  dirs.push(d);
  return join(d, "vault");
};
afterEach(() => dirs.splice(0).forEach((d) => rmSync(d, { recursive: true, force: true })));

describe("vault", () => {
  it("keeps the record encrypted, and wipe removes it", () => {
    const at = dir();
    const v = new Vault(at, keystore);
    expect(v.write(record)).toBe(true);
    expect(readFileSync(join(at, "device.bin")).toString()).not.toContain("Counter 1");
    expect(v.read()).toEqual(record);
    v.wipe();
    expect(v.read()).toBeNull();
  });
  it("writes nothing without a keystore", () => {
    const v = new Vault(dir(), { ...keystore, isEncryptionAvailable: () => false });
    expect(v.write(record)).toBe(false);
    expect(v.read()).toBeNull();
  });
  it("refuses bad input", () => {
    expect(parseDeviceRecord({ id: "x", name: "a" })).toBeNull();
    expect(parseDeviceRecord({ id: record.id, name: " " })).toBeNull();
    expect(parseDeviceRecord(null)).toBeNull();
  });
});

describe("idle lock", () => {
  it("fires once per idle spell", () => {
    const crossed = idleLockTracker(60);
    expect([crossed(10), crossed(61), crossed(90), crossed(0), crossed(70)]).toEqual([false, true, false, false, true]);
    expect(idleLockTracker(0)(999)).toBe(false);
  });
});
