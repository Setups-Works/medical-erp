import { describe, expect, it } from "vitest";
import { conversionFactor, unitConversionCreate } from "../src/unitConversions";

describe("unit conversion factor (CAT-17)", () => {
  it.each(["2", "10", "100.5", "1.001", "99999999999.999", " 12 "])("accepts %j", (v) => {
    expect(conversionFactor.safeParse(v).success).toBe(true);
  });

  it.each(["", "1", "1.0", "0.5", "-5", "ten", "10.1234", "123456789012", "1,5"])("refuses %j with the API's words", (v) => {
    const r = conversionFactor.safeParse(v);
    expect(r.success).toBe(false);
    if (!r.success) expect(r.error.issues[0]?.message).toBe("Enter a number above 1, with up to 3 decimals.");
  });

  it("needs two different units", () => {
    expect(unitConversionCreate.safeParse({ fromUnitId: "a", toUnitId: "a", factor: "10" }).success).toBe(false);
    expect(unitConversionCreate.safeParse({ fromUnitId: "a", toUnitId: "b", factor: "10" }).success).toBe(true);
    const missing = unitConversionCreate.safeParse({ fromUnitId: "", toUnitId: "", factor: "10" });
    expect(missing.success).toBe(false);
  });
});
