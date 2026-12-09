import { describe, expect, it } from "vitest";
import { hsnSummaryRangeForm } from "../src/taxation";

// The window comes from the API's options, so these tests pass it in; 30 is an arbitrary placeholder.
const form = hsnSummaryRangeForm(30);

describe("hsnSummaryRangeForm", () => {
  it("takes From on or before To, the window's last day included", () => {
    for (const r of [
      { from: "2026-06-01", to: "2026-06-01" },
      { from: "2026-06-01", to: "2026-06-30" },
    ]) {
      expect(form.safeParse(r).success, JSON.stringify(r)).toBe(true);
    }
  });

  it("asks for both dates", () => {
    for (const r of [
      { from: "", to: "2026-06-01" },
      { from: "2026-06-01", to: "" },
    ]) {
      const res = form.safeParse(r);
      expect(res.success, JSON.stringify(r)).toBe(false);
      expect(res.error?.issues[0]?.message).toBe("Pick the dates.");
    }
  });

  it("refuses From after To with the API's message", () => {
    const res = form.safeParse({ from: "2026-06-30", to: "2026-06-01" });
    expect(res.success).toBe(false);
    expect(res.error?.issues[0]?.message).toBe("The 'from' date can't be after the 'to' date.");
    expect(res.error?.issues[0]?.path).toEqual(["from"]);
  });

  it("refuses a window longer than the configured days, with the API's message", () => {
    const res = form.safeParse({ from: "2026-06-01", to: "2026-07-01" });
    expect(res.success).toBe(false);
    expect(res.error?.issues[0]?.message).toBe("Pick a period of at most 30 days.");
    expect(hsnSummaryRangeForm(31).safeParse({ from: "2026-06-01", to: "2026-07-01" }).success).toBe(true);
  });
});
