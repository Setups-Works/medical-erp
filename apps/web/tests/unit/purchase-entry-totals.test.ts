import { describe, expect, it } from "vitest";
import { addDays, checkBillTotal, estimateEntry } from "@/features/purchase/entryTotals";

const line = (over: Partial<Parameters<typeof estimateEntry>[0][number]> = {}) => ({ qty: "10", freeQty: "", rate: "100", schemePct: "", discountPct: "", ...over });

describe("purchase entry estimate", () => {
  it("takes the scheme off first, then the trade discount, then adds GST and charges", () => {
    const e = estimateEntry([line({ schemePct: "10", discountPct: "5", freeQty: "2" })], ["12"], ["60.50", ""]);
    expect(e).toMatchObject({ qty: "10", free: "2", gross: "1000.00", discount: "145.00", taxable: "855.00", gst: "102.60", charges: "60.50", total: "1018.10", complete: true });
    expect(e.lines[0]).toEqual({ taxable: "855.00", gst: "102.60", amount: "957.60" });
  });

  it("groups GST by rate, lowest first, reading 5 and 5.00 as one rate", () => {
    const e = estimateEntry([line(), line({ qty: "1" }), line({ qty: "2" })], ["18", "5.00", "5"], []);
    expect(e.rates).toEqual([{ rate: "5", taxable: "300.00", gst: "15.00" }, { rate: "18", taxable: "1000.00", gst: "180.00" }]);
  });

  it("says it is incomplete while a line's GST rate is not known, and leaves that GST out", () => {
    const e = estimateEntry([line(), line()], ["12", undefined], []);
    expect(e.complete).toBe(false);
    expect(e.lines[1]).toEqual({ taxable: "1000.00", gst: "", amount: "1000.00" });
    expect(e.total).toBe("2120.00");
  });

  it("counts blank, half-typed and out-of-range entries as 0", () => {
    expect(estimateEntry([line({ qty: "", rate: "12." }), line({ discountPct: "250" })], ["0", "0"], ["abc"]).total).toBe("1000.00");
    expect(estimateEntry([], [], []).total).toBe("0.00");
  });

  it("matches the supplier's total exactly or rounded to the rupee, and names the difference otherwise", () => {
    expect(checkBillTotal("1018.10", "1018.10")).toEqual({ state: "match" });
    expect(checkBillTotal("1018", "1018.10")).toEqual({ state: "match" });
    expect(checkBillTotal("1020", "1018.10")).toEqual({ state: "differs", by: "1.90" });
    expect(checkBillTotal(" ", "1018.10")).toEqual({ state: "empty" });
    expect(checkBillTotal("1,018", "1018.10")).toEqual({ state: "invalid" });
  });

  it("adds credit days across a month and a leap day", () => {
    expect(addDays("2026-12-23", 30)).toBe("2027-01-22");
    expect(addDays("2028-02-28", 1)).toBe("2028-02-29");
    expect(addDays("", 30)).toBe("");
  });
});
