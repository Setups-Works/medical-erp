import { describe, expect, it } from "vitest";
import { priceListForm, priceRateForm } from "./priceList";

describe("price list rules", () => {
  it("needs a name of up to 80 characters", () => {
    expect(priceListForm.safeParse({ name: "  ", active: true }).success).toBe(false);
    expect(priceListForm.safeParse({ name: "a".repeat(81), active: true }).success).toBe(false);
    expect(priceListForm.safeParse({ name: "Hospital rate", active: true }).success).toBe(true);
  });

  it("needs a rate above zero with up to 4 decimals", () => {
    for (const rate of ["0", "0.0000", "", "-1", "1.23456", "abc"]) expect(priceRateForm.safeParse({ rate }).success).toBe(false);
    for (const rate of ["0.0001", "12", "12.5000"]) expect(priceRateForm.safeParse({ rate }).success).toBe(true);
  });
});
