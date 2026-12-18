import { describe, expect, it } from "vitest";
import { ageText, barWidth, daysText, historyLine, hourChoices, moneyInput, parseStatus, pctText, statusBadge } from "@/features/credit/utils";

describe("credit utils", () => {
  it("names statuses with a safe fallback and parses the filter", () => {
    expect(statusBadge("NEAR_LIMIT")).toEqual({ label: "Near limit", tint: "amber" });
    expect(statusBadge("OVER_LIMIT").tint).toBe("red");
    expect(statusBadge("NO_LIMIT").label).toBe("No limit");
    expect(statusBadge("???")).toEqual({ label: "Unknown", tint: "slate" });
    expect(parseStatus("OVERDUE")).toBe("OVERDUE");
    expect(parseStatus("ALL")).toBeUndefined();
    expect(parseStatus(undefined)).toBeUndefined();
  });

  it("writes the use bar and its percentage from the API's text", () => {
    expect(pctText("50.00")).toBe("50%");
    expect(pctText("120.50")).toBe("120.5%");
    expect(pctText("0.00")).toBe("0%");
    expect(pctText(null)).toBe("");
    expect(barWidth("120.00")).toBe(100);
    expect(barWidth("33.33")).toBeCloseTo(33.33);
    expect(barWidth(undefined)).toBe(0);
  });

  it("writes days, ages and limits as plain text", () => {
    expect(daysText(30)).toBe("30 days");
    expect(daysText(1)).toBe("1 day");
    expect(daysText(null)).toBe("");
    expect(ageText(0)).toBe("Today");
    expect(ageText(45)).toBe("45 days old");
    expect(ageText(null)).toBe("");
    expect(moneyInput("1000.0000")).toBe("1000");
    expect(moneyInput("2500.5000")).toBe("2500.5");
    expect(moneyInput("0.0000")).toBe("0");
    expect(moneyInput("100")).toBe("100");
    expect(moneyInput(undefined)).toBe("");
  });

  it("offers override windows up to what the API allows", () => {
    expect(hourChoices(24).map((c) => c.value)).toEqual(["1", "4", "8", "24"]);
    expect(hourChoices(6).map((c) => c.value)).toEqual(["1", "4", "6"]);
    expect(hourChoices(undefined).map((c) => c.value)).toEqual(["1", "4", "8", "24"]);
  });

  it("reads a history entry in one line", () => {
    expect(historyLine({ kind: "TERMS_CHANGED", oldLimit: "1000.00", newLimit: "2500.50", oldDays: 30, newDays: 45 })).toContain("₹1,000.00 to ₹2,500.50");
    expect(historyLine({ kind: "TERMS_CHANGED", oldLimit: "1000.00", newLimit: null, oldDays: 30, newDays: null })).toBe("Limit ₹1,000.00 to no limit; credit days 30 days to none");
    expect(historyLine({ kind: "OVERRIDE_GRANTED", amount: "500.00" })).toContain("₹500.00");
    expect(historyLine({ kind: "OTHER", summary: "Something" })).toBe("Something");
  });
});
