import { describe, expect, it } from "vitest";
import { flagCreate, flagEdit, releaseCreate, releaseHalt } from "../src/releases";

describe("flag rules (PLT-39)", () => {
  const base = { name: "New billing", description: "", enabled: false, earlyAccessEnabled: true };

  it("accepts a lower-case dotted code and trims the name", () => {
    const r = flagCreate.parse({ ...base, code: " billing.new-screen ", name: "  New billing  " });
    expect(r.code).toBe("billing.new-screen");
    expect(r.name).toBe("New billing");
  });

  it.each(["", "Bad Code", "ab", "1abc", "a".repeat(61), "has space"])("refuses the code %j", (code) => {
    expect(flagCreate.safeParse({ ...base, code }).success).toBe(false);
  });

  it("needs a name and keeps the description short", () => {
    expect(flagEdit.safeParse({ ...base, name: " " }).success).toBe(false);
    expect(flagEdit.safeParse({ ...base, description: "x".repeat(301) }).success).toBe(false);
    expect(flagEdit.safeParse({ ...base, name: "x".repeat(121) }).success).toBe(false);
  });
});

describe("desktop release rules (PLT-39)", () => {
  it.each(["1.4.0", "10.0.12", "1.4.0-beta.1"])("accepts the version %s", (appVersion) => {
    expect(releaseCreate.safeParse({ appVersion, channel: "STABLE", notes: "" }).success).toBe(true);
  });

  it.each(["", "v1", "1.4", "1.4.0.1", "1.4.x"])("refuses the version %j", (appVersion) => {
    expect(releaseCreate.safeParse({ appVersion, channel: "STABLE", notes: "" }).success).toBe(false);
  });

  it("needs a channel and short notes", () => {
    expect(releaseCreate.safeParse({ appVersion: "1.0.0", channel: "", notes: "" }).success).toBe(false);
    expect(releaseCreate.safeParse({ appVersion: "1.0.0", channel: "STABLE", notes: "x".repeat(501) }).success).toBe(false);
  });

  it("asks for a reason of 3 to 200 characters to halt", () => {
    expect(releaseHalt.safeParse({ reason: "ab" }).success).toBe(false);
    expect(releaseHalt.safeParse({ reason: "Crash spike" }).success).toBe(true);
    expect(releaseHalt.safeParse({ reason: "x".repeat(201) }).success).toBe(false);
  });
});
