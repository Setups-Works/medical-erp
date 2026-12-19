import { describe, expect, it } from "vitest";
import { purchasePriceAnalysisFilter } from "../src/purchase";

describe("purchasePriceAnalysisFilter", () => {
  it("accepts blank optional filters", () => {
    expect(purchasePriceAnalysisFilter.safeParse({
      q: "", supplierId: "", from: "", to: "",
    }).success).toBe(true);
  });

  it("refuses from after to", () => {
    const r = purchasePriceAnalysisFilter.safeParse({
      q: "", supplierId: "", from: "2026-12-10", to: "2026-12-01",
    });
    expect(r.success).toBe(false);
  });

  it("accepts a valid date range", () => {
    expect(purchasePriceAnalysisFilter.safeParse({
      q: "", supplierId: "", from: "2026-12-01", to: "2026-12-10",
    }).success).toBe(true);
  });
});
