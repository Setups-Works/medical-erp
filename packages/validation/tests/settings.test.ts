import { describe, expect, it } from "vitest";
import { DISCOUNT_LIMIT_MESSAGE, discountLimitForm, settingFieldName, settingsForm } from "../src/settings";

describe("discountLimitForm", () => {
  it("takes 0 to 100 with up to 2 decimals", () => {
    for (const v of ["0", "10", "10.5", "10.25", "100", "100.00", "0.01"]) {
      expect(discountLimitForm.safeParse({ maxDiscountPct: v }).success, v).toBe(true);
    }
  });

  it("treats empty as no cap", () => {
    expect(discountLimitForm.parse({ maxDiscountPct: "  " }).maxDiscountPct).toBeNull();
    expect(discountLimitForm.parse({ maxDiscountPct: " 12.5 " }).maxDiscountPct).toBe("12.5");
  });

  it("refuses everything else with the API's sentence", () => {
    for (const v of ["100.01", "101", "-1", "1.234", "abc", "1e2", "10%", "1000"]) {
      const r = discountLimitForm.safeParse({ maxDiscountPct: v });
      expect(r.success, v).toBe(false);
      expect(r.error?.issues[0]?.message).toBe(DISCOUNT_LIMIT_MESSAGE);
    }
  });
});

describe("settingsForm", () => {
  const defs = [
    { key: "stock.near_expiry_days", type: "INTEGER", min: 1, max: 365 },
    { key: "stock.fefo_default", type: "BOOLEAN" },
    { key: "invoice.paper_size", type: "LIST", options: [{ code: "A4" }, { code: "A5" }] },
  ];
  const ok = { stock__near_expiry_days: "90", stock__fefo_default: "true", invoice__paper_size: "A4" };

  it("flattens keys without dots", () => {
    expect(settingFieldName("stock.near_expiry_days")).toBe("stock__near_expiry_days");
  });

  it("accepts a valid form", () => {
    expect(settingsForm(defs).safeParse(ok).success).toBe(true);
  });

  it("checks an integer against the limits the API sent", () => {
    const schema = settingsForm(defs);
    for (const v of ["0", "366", "1.5", "", "abc", "-3"]) {
      const r = schema.safeParse({ ...ok, stock__near_expiry_days: v });
      expect(r.success, v).toBe(false);
      expect(r.error?.issues[0]?.message).toBe("Enter a whole number from 1 to 365.");
    }
    expect(schema.safeParse({ ...ok, stock__near_expiry_days: "365" }).success).toBe(true);
  });

  it("says so when an integer has no upper limit", () => {
    const r = settingsForm([{ key: "a.b", type: "INTEGER", min: 0 }]).safeParse({ a__b: "x" });
    expect(r.error?.issues[0]?.message).toBe("Enter a whole number, 0 or more.");
  });

  it("only takes listed options and true / false", () => {
    const schema = settingsForm(defs);
    expect(schema.safeParse({ ...ok, invoice__paper_size: "A3" }).error?.issues[0]?.message).toBe("Choose one of the options.");
    expect(schema.safeParse({ ...ok, stock__fefo_default: "yes" }).success).toBe(false);
  });
});

describe("TEXT settings (invoice look)", () => {
  const upi = { key: "invoice.upi_id", type: "TEXT", max: 100, pattern: "^[a-zA-Z0-9.\\-_]{2,256}@[a-zA-Z]{2,64}$" };
  const terms = { key: "invoice.terms", type: "TEXT", max: 20 };

  it("accepts empty (the bill leaves that part out) and a well-formed UPI ID", () => {
    const form = settingsForm([upi]);
    for (const v of ["", "   ", "shop@okbank", "shop.name-1@ybl"]) expect(form.safeParse({ invoice__upi_id: v }).success, v).toBe(true);
  });

  it("refuses a value that is not a UPI ID", () => {
    const form = settingsForm([upi]);
    for (const v of ["shop", "shop@", "@bank", "shop @bank", "shop@bank1"]) expect(form.safeParse({ invoice__upi_id: v }).success, v).toBe(false);
  });

  it("trims the ends and keeps the limit", () => {
    const form = settingsForm([terms]);
    expect(form.parse({ invoice__terms: "  Thank you  " }).invoice__terms).toBe("Thank you");
    expect(form.safeParse({ invoice__terms: "x".repeat(20) }).success).toBe(true);
    expect(form.safeParse({ invoice__terms: "x".repeat(21) }).success).toBe(false);
  });

  it("allows a line break and refuses other control characters", () => {
    const form = settingsForm([terms]);
    expect(form.safeParse({ invoice__terms: "a\nb" }).success).toBe(true);
    expect(form.safeParse({ invoice__terms: "a\u0007b" }).success).toBe(false);
  });
});
