import { describe, expect, it } from "vitest";
import { companyDiscountForm, priceRuleForm } from "@marunthagam/validation";

describe("margin price rule (PRC-03)", () => {
  const ok = { priceListId: "l", scopeType: "ALL" as const, scopeId: "", kind: "MRP_LESS_PCT" as const, pct: "20" };
  it("accepts MRP less 20%", () => {
    expect(priceRuleForm.safeParse(ok).success).toBe(true);
  });
  it("MRP less a percent stays below 100; a mark-up goes up to 1000", () => {
    expect(priceRuleForm.safeParse({ ...ok, pct: "100" }).success).toBe(false);
    expect(priceRuleForm.safeParse({ ...ok, kind: "COST_PLUS_PCT", pct: "150" }).success).toBe(true);
    expect(priceRuleForm.safeParse({ ...ok, kind: "COST_PLUS_PCT", pct: "1001" }).success).toBe(false);
    expect(priceRuleForm.safeParse({ ...ok, pct: "1.23456" }).success).toBe(false);
  });
  it("a scoped rule needs its manufacturer or medicine", () => {
    expect(priceRuleForm.safeParse({ ...ok, scopeType: "ITEM" }).success).toBe(false);
    expect(priceRuleForm.safeParse({ ...ok, scopeType: "MANUFACTURER", scopeId: "m" }).success).toBe(true);
    expect(priceRuleForm.safeParse({ ...ok, priceListId: "" }).success).toBe(false);
  });
});

describe("company discount (PRC-11)", () => {
  const ok = { manufacturerId: "m", priceListId: "", discountPct: "5", validFrom: "", validTo: "" };
  it("a discount is above 0 up to 100 with 2 decimals", () => {
    expect(companyDiscountForm.safeParse(ok).success).toBe(true);
    expect(companyDiscountForm.safeParse({ ...ok, discountPct: "0" }).success).toBe(false);
    expect(companyDiscountForm.safeParse({ ...ok, discountPct: "100.5" }).success).toBe(false);
    expect(companyDiscountForm.safeParse({ ...ok, discountPct: "8.555" }).success).toBe(false);
  });
  it("needs a manufacturer and an end date not before the start", () => {
    expect(companyDiscountForm.safeParse({ ...ok, manufacturerId: "" }).success).toBe(false);
    expect(companyDiscountForm.safeParse({ ...ok, validFrom: "2026-12-10", validTo: "2026-12-01" }).success).toBe(false);
    expect(companyDiscountForm.safeParse({ ...ok, validFrom: "2026-12-10", validTo: "2026-12-31" }).success).toBe(true);
  });
});
