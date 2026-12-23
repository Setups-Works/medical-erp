import { describe, expect, it } from "vitest";
import { openBackup, sealBackup } from "../src/devices/backup";
import { ServerClock } from "../src/devices/clock";
import { Vault } from "../src/devices/vault";
import { mkdtempSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

const bill = { deviceId: "d", key: "0190a000-0000-7000-8000-000000000001", issuedAt: "2026-12-01T10:00:00Z", payload: '{"patient":"Synthetic"}', signature: "s" };

describe("offline backup (DSK-06)", () => {
  it("opens only with the same passphrase and keeps nothing readable", () => {
    const file = sealBackup([bill], "correct horse battery", new Date());
    expect(file).not.toContain("Synthetic");
    expect(openBackup(file, "correct horse battery")).toEqual([bill]);
    expect(openBackup(file, "wrong passphrase!")).toBeNull();
    expect(openBackup("not a backup", "correct horse battery")).toBeNull();
  });
});

describe("server clock (LIC-07)", () => {
  it("never moves back and survives a restart", () => {
    const vault = new Vault(mkdtempSync(join(tmpdir(), "clk-")), { isEncryptionAvailable: () => true, encryptString: (s) => Buffer.from(s), decryptString: (b) => b.toString() });
    const clock = new ServerClock(vault);
    clock.note("Tue, 01 Dec 2026 10:00:00 GMT");
    clock.note("Mon, 30 Nov 2026 10:00:00 GMT");
    clock.note("nonsense");
    expect(new ServerClock(vault).read()).toBe(Date.parse("2026-12-01T10:00:00Z"));
  });
});
