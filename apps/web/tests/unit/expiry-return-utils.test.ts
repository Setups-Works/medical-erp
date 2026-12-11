import { describe, expect, it } from "vitest";
import { RETURN_MODES, modeReason, returnModeOf } from "@/features/returns/utils";

describe("returnModeOf", () => {
  it("knows the expiry variant", () => {
    expect(returnModeOf("expiry")).toBe(RETURN_MODES.expiry);
    expect(returnModeOf("expiry")?.expiredOnly).toBe(true);
  });

  it("treats a missing, empty or unknown type as the normal form", () => {
    expect(returnModeOf(null)).toBeNull();
    expect(returnModeOf(undefined)).toBeNull();
    expect(returnModeOf("")).toBeNull();
    expect(returnModeOf("EXPIRY")).toBeNull();
    expect(returnModeOf("nonsense")).toBeNull();
  });

  it("is not fooled by names every object has", () => {
    expect(returnModeOf("toString")).toBeNull();
    expect(returnModeOf("constructor")).toBeNull();
    expect(returnModeOf("__proto__")).toBeNull();
  });
});

describe("modeReason", () => {
  const reasons = [
    { code: "BREAKAGE", label: "Breakage" },
    { code: "EXPIRED", label: "Expired" },
  ];

  it("finds the variant's option by its code and keeps the API's label", () => {
    expect(modeReason(reasons, returnModeOf("expiry"))).toEqual({ code: "EXPIRED", label: "Expired" });
  });

  it("is undefined when the API has no such option, or there is no variant", () => {
    expect(modeReason([{ code: "BREAKAGE", label: "Breakage" }], returnModeOf("expiry"))).toBeUndefined();
    expect(modeReason(reasons, null)).toBeUndefined();
  });
});

describe("damage mode", () => {
  it("locks to breakage and is not limited to expired batches", () => {
    expect(returnModeOf("damage")).toBe(RETURN_MODES.damage);
    expect(returnModeOf("damage")?.reasonCode).toBe("BREAKAGE");
    expect(returnModeOf("damage")?.expiredOnly).toBe(false);
  });
});
