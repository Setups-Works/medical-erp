import { describe, expect, it } from "vitest";
import { CEILING_MESSAGES, ceilingPriceForm, type CeilingPriceForm } from "../src/ceilingPrice";

const valid: CeilingPriceForm = {
  itemId: "00000000-0000-7000-8000-000000000001",
  ceilingPrice: "12.5",
  validFrom: "2026-04-01",
  notificationNo: "S.O. 1 (E)",
  notificationDate: "2026-03-20",
  note: "",
};
const errorsOf = (v: Partial<CeilingPriceForm>) => {
  const r = ceilingPriceForm.safeParse({ ...valid, ...v });
  return r.success ? {} : Object.fromEntries(r.error.issues.map((i) => [i.path.join("."), i.message]));
};

describe("ceiling price form (CMP-12)", () => {
  it("accepts a complete entry and tidies the text", () => {
    const out = ceilingPriceForm.parse({ ...valid, notificationNo: "  S.O.   1 (E) ", note: "  from the  list " });
    expect(out.notificationNo).toBe("S.O. 1 (E)");
    expect(out.note).toBe("from the list");
    expect(out.ceilingPrice).toBe("12.5");
  });

  it("needs the medicine, price, start date and notification", () => {
    expect(errorsOf({ itemId: "", ceilingPrice: "", validFrom: "", notificationNo: " ", notificationDate: "" })).toEqual({
      itemId: CEILING_MESSAGES.item,
      ceilingPrice: CEILING_MESSAGES.price,
      validFrom: CEILING_MESSAGES.validFrom,
      notificationNo: CEILING_MESSAGES.notificationNo,
      notificationDate: CEILING_MESSAGES.notificationDate,
    });
  });

  it("takes a price above zero with at most 4 decimals", () => {
    for (const price of ["0", "0.0000", "-1", "abc", "1,5"]) expect(errorsOf({ ceilingPrice: price })).toEqual({ ceilingPrice: CEILING_MESSAGES.priceAboveZero });
    expect(errorsOf({ ceilingPrice: "1.00001" })).toEqual({ ceilingPrice: CEILING_MESSAGES.priceDecimals });
    for (const price of ["0.0001", "25", "999.9999"]) expect(errorsOf({ ceilingPrice: price })).toEqual({});
  });

  it("does not take a notification date in the future", () => {
    expect(errorsOf({ notificationDate: "2999-01-01" })).toEqual({ notificationDate: CEILING_MESSAGES.notificationDateFuture });
  });

  it("limits the lengths", () => {
    expect(errorsOf({ notificationNo: "x".repeat(101) })).toEqual({ notificationNo: CEILING_MESSAGES.notificationNoLong });
    expect(errorsOf({ notificationNo: "x".repeat(100) })).toEqual({});
    expect(errorsOf({ note: "x".repeat(301) })).toEqual({ note: CEILING_MESSAGES.noteLong });
  });

  it("refuses control characters", () => {
    expect(errorsOf({ note: "a\u0007b" })).toEqual({ note: CEILING_MESSAGES.control });
  });
});
