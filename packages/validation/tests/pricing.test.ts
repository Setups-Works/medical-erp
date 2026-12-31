import { describe, expect, it } from "vitest";
import { freeQtySchemeForm, SCHEME_DATES_MESSAGE, SCHEME_QTY_MESSAGE } from "../src/pricing";

const ok = { itemId: "i1", appliesTo: "SALE", buyQty: "10", freeQty: "1", validFrom: "2026-12-04", active: true } as const;
const errorOf = (v: unknown, path: string) => {
  const r = freeQtySchemeForm.safeParse(v);
  return r.success ? undefined : r.error.issues.find((i) => i.path.join(".") === path)?.message;
};

describe("free-quantity scheme form (same rules as FreeQtyRules in marunthagam-api)", () => {
  it("accepts a whole and a half scheme", () => {
    expect(freeQtySchemeForm.safeParse(ok).success).toBe(true);
    expect(freeQtySchemeForm.safeParse({ ...ok, freeQty: "0.5", validTo: "2027-03-31", notes: " Offer " }).success).toBe(true);
  });

  it("refuses quantities that are 0, too big, too precise or not numbers", () => {
    for (const bad of ["0", "0.000", "100000", "1.2345", "-1", "01", "", "abc"]) {
      expect(errorOf({ ...ok, buyQty: bad }, "buyQty")).toBe(SCHEME_QTY_MESSAGE);
      expect(errorOf({ ...ok, freeQty: bad }, "freeQty")).toBe(SCHEME_QTY_MESSAGE);
    }
  });

  it("needs a medicine, a use and a first day; the last day can't be before it", () => {
    expect(errorOf({ ...ok, itemId: "" }, "itemId")).toBe("Choose a medicine.");
    expect(errorOf({ ...ok, appliesTo: "GIFT" }, "appliesTo")).toBe("Choose where the scheme is used.");
    expect(errorOf({ ...ok, validFrom: "" }, "validFrom")).toBe("Choose the first day.");
    expect(errorOf({ ...ok, validTo: "2026-12-03" }, "validTo")).toBe(SCHEME_DATES_MESSAGE);
    expect(freeQtySchemeForm.safeParse({ ...ok, validTo: "2026-12-04" }).success).toBe(true);
  });

  it("keeps notes to 200 characters", () => {
    expect(errorOf({ ...ok, notes: "x".repeat(201) }, "notes")).toBe("Keep notes to 200 characters.");
  });
});

import { billLineAmount, tradeSchemeForm, TRADE_AMOUNT_MESSAGE, TRADE_PCT_MESSAGE } from "../src/pricing";

describe("trade scheme form (same rules as TradeSchemeRules in marunthagam-api)", () => {
  const base = { name: "Festival", validFrom: "2026-12-18", active: true } as const;
  const item = { ...base, kind: "ITEM_PERCENT", itemId: "i1", discountPct: "5" } as const;
  const spend = { ...base, kind: "VALUE_PERCENT", minSpend: "10000", discountPct: "4.5" } as const;
  const gift = { ...base, kind: "VALUE_FREE_GOODS", minSpend: "5000", freeItemId: "i2", freeQty: "2" } as const;
  const err = (v: unknown, path: string) => {
    const r = tradeSchemeForm.safeParse(v);
    return r.success ? undefined : r.error.issues.find((i) => i.path.join(".") === path)?.message;
  };

  it("accepts each kind with its own fields", () => {
    for (const v of [item, spend, gift]) expect(tradeSchemeForm.safeParse(v).success).toBe(true);
    expect(tradeSchemeForm.safeParse({ ...item, partyId: "p1", validTo: "2027-01-01", notes: " x " }).success).toBe(true);
  });

  it("refuses percentages that are 0, above 100, too precise or not numbers", () => {
    for (const bad of ["0", "0.00", "100.01", "1.234", "-1", "abc", ""]) expect(err({ ...item, discountPct: bad }, "discountPct")).toBe(TRADE_PCT_MESSAGE);
    expect(tradeSchemeForm.safeParse({ ...item, discountPct: "100" }).success).toBe(true);
  });

  it("refuses thresholds that are 0, negative or too precise", () => {
    for (const bad of ["0", "-5", "1.234", "abc", ""]) expect(err({ ...spend, minSpend: bad }, "minSpend")).toBe(TRADE_AMOUNT_MESSAGE);
  });

  it("needs the fields of the kind", () => {
    expect(err({ ...item, itemId: "" }, "itemId")).toBe("Choose the medicine this scheme is for.");
    expect(err({ ...gift, freeItemId: "" }, "freeItemId")).toBe("Choose the medicine given free.");
    expect(err({ ...gift, freeQty: "0" }, "freeQty")).toBe(SCHEME_QTY_MESSAGE);
    expect(err({ ...base, kind: "GIFT" }, "kind")).toBe("Choose the kind of scheme.");
  });

  it("checks name and dates", () => {
    expect(err({ ...item, name: " " }, "name")).toBe("Give the scheme a name.");
    expect(err({ ...item, name: "x".repeat(81) }, "name")).toContain("80");
    expect(err({ ...item, validTo: "2026-12-17" }, "validTo")).toBe(SCHEME_DATES_MESSAGE);
  });

  it("reads bill line amounts", () => {
    expect(billLineAmount.safeParse("0").success).toBe(true);
    expect(billLineAmount.safeParse("7000.50").success).toBe(true);
    expect(billLineAmount.safeParse("-1").success).toBe(false);
    expect(billLineAmount.safeParse("1.234").success).toBe(false);
  });
});
