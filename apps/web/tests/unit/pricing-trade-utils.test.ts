import { describe, expect, it } from "vitest";
import { benefitText, kindLabel, parseKind, pctText } from "@/features/pricing/utils";

const money = (v: string | undefined) => `₹${v}`;

describe("trade scheme words", () => {
  it("names the kinds and parses only the closed list", () => {
    expect(kindLabel("ITEM_PERCENT")).toBe("Scheme % on a medicine");
    expect(kindLabel("nope")).toBe("Unknown");
    expect(parseKind("VALUE_FREE_GOODS")).toBe("VALUE_FREE_GOODS");
    expect(parseKind("GIFT")).toBeUndefined();
    expect(parseKind(null)).toBeUndefined();
  });

  it("trims percentage text without arithmetic", () => {
    expect(pctText("5.00")).toBe("5");
    expect(pctText("12.50")).toBe("12.5");
    expect(pctText("100.00")).toBe("100");
  });

  it("says the benefit of each kind", () => {
    expect(benefitText({ kind: "ITEM_PERCENT", discountPct: "5.00" }, money)).toBe("5% off");
    expect(benefitText({ kind: "VALUE_PERCENT", discountPct: "4.50", minSpend: "10000.00" }, money)).toBe("4.5% off on ₹10000.00 or more");
    expect(benefitText({ kind: "VALUE_FREE_GOODS", freeQty: "2.000", freeItemName: "Amoxycillin", minSpend: "5000.00" }, money)).toBe("2 × Amoxycillin free on ₹5000.00 or more");
  });
});
