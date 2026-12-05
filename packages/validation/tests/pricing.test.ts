import { describe, expect, it } from "vitest";
import { freeQtySchemeForm, SCHEME_DATES_MESSAGE, SCHEME_QTY_MESSAGE } from "../src/pricing";

const ok = { itemId: "i1", appliesTo: "SALE", buyQty: "10", freeQty: "1", validFrom: "2026-12-04", active: true } as const;
const errorOf = (v: unknown, path: string) => {
  const r = freeQtySchemeForm.safeParse(v);
  return r.success ? undefined : r.error.issues.find((i) => i.path.join(".") === path)?.message;
};

describe("free-quantity scheme form (same rules as FreeQtyRules in meno-api)", () => {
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
