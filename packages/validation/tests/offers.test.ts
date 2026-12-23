import { describe, expect, it } from "vitest";
import { offerForm, type OfferValues } from "../src";

const base: OfferValues = {
  name: "Diwali offer", kind: "BILL", branchId: "", priority: "10", combinable: true, benefit: "PERCENT", value: "10", maxDiscount: "", minBill: "", minQty: "", buyQty: "", getQty: "", nearExpiryDays: "",
  validFrom: "2026-12-01", validTo: "", weekdays: [1, 2, 3, 4, 5, 6, 7], fromTime: "", toTime: "", segmentId: "", spendDays: "", spendMin: "", couponCode: "", maxUses: "", maxUsesPerCustomer: "", targets: [], active: true,
};
const target = (id: string, qty = "1") => ({ type: "ITEM" as const, id, name: id, qty, reward: false });
const wrong = (change: Partial<OfferValues>) => {
  const r = offerForm.safeParse({ ...base, ...change });
  return r.success ? [] : r.error.issues.map((i) => i.path[0]);
};

describe("offerForm", () => {
  it("accepts a plain offer of every kind", () => {
    expect(wrong({})).toEqual([]);
    expect(wrong({ kind: "ITEM", benefit: "AMOUNT", value: "150" })).toEqual([]);
    expect(wrong({ kind: "BUY_GET", value: "100", buyQty: "2", getQty: "1" })).toEqual([]);
    expect(wrong({ kind: "COMBO", targets: [target("a"), target("b", "2")] })).toEqual([]);
  });
  it("checks the value", () => {
    expect(wrong({ value: "0" })).toEqual(["value"]);
    expect(wrong({ value: "101" })).toEqual(["value"]);
    expect(wrong({ value: "1.234" })).toEqual(["value"]);
    expect(wrong({ benefit: "AMOUNT", value: "101" })).toEqual([]);
  });
  it("checks dates, hours, days and codes", () => {
    expect(wrong({ validTo: "2026-11-30" })).toEqual(["validTo"]);
    expect(wrong({ fromTime: "18:00", toTime: "09:00" })).toEqual(["toTime"]);
    expect(wrong({ fromTime: "18:00" })).toEqual(["toTime"]);
    expect(wrong({ fromTime: "9:00", toTime: "18:00" })).toEqual(["fromTime"]);
    expect(wrong({ weekdays: [] })).toEqual(["weekdays"]);
    expect(wrong({ couponCode: "A B" })).toEqual(["couponCode"]);
  });
  it("needs both halves of a spend rule and what the kind needs", () => {
    expect(wrong({ spendDays: "30" })).toEqual(["spendMin"]);
    expect(wrong({ spendMin: "500" })).toEqual(["spendDays"]);
    expect(wrong({ kind: "BUY_GET", value: "100" })).toEqual(["buyQty", "getQty"]);
    expect(wrong({ kind: "COMBO", targets: [target("a")] })).toEqual(["targets"]);
    expect(wrong({ kind: "COMBO", targets: [target("a"), target("b", "0")] })).toEqual(["targets"]);
  });
});
