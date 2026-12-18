import { describe, expect, it } from "vitest";
import { CUSTOMER_HISTORY_DATE_MESSAGE, CUSTOMER_HISTORY_RANGE_MESSAGE, customerHistoryFilter } from "../src/customerHistory";

describe("customerHistoryFilter", () => {
  it("accepts blanks, one end, and a good period (inclusive, same day allowed)", () => {
    expect(customerHistoryFilter.safeParse({ from: "", to: "" }).success).toBe(true);
    expect(customerHistoryFilter.safeParse({ from: "2026-05-01", to: "" }).success).toBe(true);
    expect(customerHistoryFilter.safeParse({ from: "2026-05-01", to: "2026-05-01" }).success).toBe(true);
  });

  it("refuses a date that is not yyyy-MM-dd", () => {
    const r = customerHistoryFilter.safeParse({ from: "01/05/2026", to: "" });
    expect(r.success).toBe(false);
    if (!r.success) expect(r.error.issues[0]?.message).toBe(CUSTOMER_HISTORY_DATE_MESSAGE);
  });

  it("refuses from after to, in the API's words", () => {
    const r = customerHistoryFilter.safeParse({ from: "2026-05-02", to: "2026-05-01" });
    expect(r.success).toBe(false);
    if (!r.success) expect(r.error.issues[0]?.message).toBe(CUSTOMER_HISTORY_RANGE_MESSAGE);
  });
});
