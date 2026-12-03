import { describe, expect, it } from "vitest";
import { AGREED_RATE_MESSAGE, agreedRateForm } from "../src/purchase";

// Placeholder amounts only: these tests check the shape rules.
const ok = { itemId: "item-1", agreedRate: "93.5" };

describe("agreedRateForm", () => {
  it("takes a rate above 0 with up to 4 decimals and 10 whole digits", () => {
    for (const v of ["1", "93.5", "0.5", "0.0001", "98.5000", "9999999999.9999"]) {
      expect(agreedRateForm.safeParse({ ...ok, agreedRate: v }).success, v).toBe(true);
    }
  });

  it("refuses zero, negatives, too many decimals or digits and text", () => {
    for (const v of ["0", "0.0000", "-1", "1.23456", "12345678901", "abc", "", "1,5", "01"]) {
      const r = agreedRateForm.safeParse({ ...ok, agreedRate: v });
      expect(r.success, v).toBe(false);
      if (!r.success) expect(r.error.issues[0]?.message).toBe(AGREED_RATE_MESSAGE);
    }
  });

  it("needs a medicine", () => {
    const r = agreedRateForm.safeParse({ itemId: "", agreedRate: "5" });
    expect(r.success).toBe(false);
    if (!r.success) expect(r.error.issues[0]?.message).toBe("Choose a medicine.");
  });
});
