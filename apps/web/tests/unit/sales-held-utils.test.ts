import { describe, expect, it } from "vitest";
import { ApiError } from "@marunthagam/api-client";
import { billName, canDiscardHeld, customerName, heldErrorMessage, heldStatus, isHeldStale, qtyWithFree, relativeTime, sentAmount, sentDiscount } from "@/features/sales/heldUtils";

const NOW = Date.parse("2026-12-08T10:00:00Z");
const ago = (minutes: number) => new Date(NOW - minutes * 60_000).toISOString();
const problem = (status: number, code: string, detail = "server text") => new ApiError(status, { code, title: code, detail });

describe("held bill helpers", () => {
  it("names an unnamed bill and a walk-in", () => {
    expect(billName(undefined)).toBe("Unnamed bill");
    expect(billName("  ")).toBe("Unnamed bill");
    expect(billName("Counter 2")).toBe("Counter 2");
    expect(customerName(null)).toBe("Walk-in customer");
    expect(customerName("Asha Devi")).toBe("Asha Devi");
  });

  it("labels the statuses and copes with an unknown one", () => {
    expect(heldStatus("HELD")).toEqual({ label: "On hold", tint: "amber" });
    expect(heldStatus("DISCARDED").label).toBe("Discarded");
    expect(heldStatus("RESUMED").label).toBe("Resumed");
    expect(heldStatus("PARKED").label).toBe("Parked");
    expect(heldStatus(undefined).label).toBe("Unknown");
  });

  it("only a bill on hold can be discarded", () => {
    expect(canDiscardHeld("HELD")).toBe(true);
    expect(canDiscardHeld("DISCARDED")).toBe(false);
    expect(canDiscardHeld("RESUMED")).toBe(false);
    expect(canDiscardHeld(undefined)).toBe(false);
  });

  it("says how long ago, in words, then the date", () => {
    expect(relativeTime(ago(0), NOW)).toBe("Just now");
    expect(relativeTime(ago(1), NOW)).toBe("1 minute ago");
    expect(relativeTime(ago(5), NOW)).toBe("5 minutes ago");
    expect(relativeTime(ago(60), NOW)).toBe("1 hour ago");
    expect(relativeTime(ago(60 * 5), NOW)).toBe("5 hours ago");
    expect(relativeTime(ago(60 * 30), NOW)).toBe("Yesterday");
    expect(relativeTime(ago(60 * 24 * 3), NOW)).toBe("3 days ago");
    expect(relativeTime(ago(60 * 24 * 10), NOW)).toMatch(/^\d{2} [A-Z][a-z]{2} 2026$/);
    expect(relativeTime(undefined, NOW)).toBe("");
  });

  it("shows amounts as sent", () => {
    expect(sentAmount("112.5")).toBe("₹112.50");
    expect(sentAmount("30.55")).toBe("₹30.55");
    expect(sentAmount("10.5555")).toBe("₹10.5555");
    expect(sentAmount(undefined)).toBe("—");
    expect(sentDiscount("10")).toBe("10%");
    expect(sentDiscount(undefined)).toBe("—");
    expect(qtyWithFree("10", "1")).toBe("10 + 1 free");
    expect(qtyWithFree("10", "0")).toBe("10");
    expect(qtyWithFree("2.5", undefined)).toBe("2.5");
  });

  it("gives friendly messages for known codes and never raw server text for unknown ones", () => {
    expect(heldErrorMessage(problem(409, "SALES_HELD_NOT_HELD"), "x")).toContain("no longer on hold");
    expect(heldErrorMessage(problem(409, "COMMON_VERSION_CONFLICT"), "x")).toContain("Someone else changed this bill");
    expect(heldErrorMessage(problem(400, "SALES_HELD_SEARCH_TOO_SHORT", "Type at least 2 letters to search."), "x")).toBe("Type at least 2 letters to search.");
    expect(heldErrorMessage(problem(400, "SOMETHING_ODD", "raw text"), "Couldn't discard the bill.")).toBe("Couldn't discard the bill.");
    expect(heldErrorMessage(new Error("boom"), "Couldn't load.")).toBe("Couldn't load.");
  });

  it("treats a changed, discarded or missing bill as stale", () => {
    expect(isHeldStale(problem(409, "COMMON_VERSION_CONFLICT"))).toBe(true);
    expect(isHeldStale(problem(409, "SALES_HELD_NOT_HELD"))).toBe(true);
    expect(isHeldStale(problem(404, "SALES_HELD_NOT_FOUND"))).toBe(true);
    expect(isHeldStale(problem(500, "HTTP_500"))).toBe(false);
    expect(isHeldStale(new Error("x"))).toBe(false);
  });
});
