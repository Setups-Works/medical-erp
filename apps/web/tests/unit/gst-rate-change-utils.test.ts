import { describe, expect, it } from "vitest";
import { canApply, changeStatusBadge, emptyRateChangeForm, formToRateChangeRequest, hsnCountText, rateMoveText, refusedHsns } from "@/features/gst/utils";

// Placeholder percentages, not statutory rates.
describe("GST rate change utils (GST-15)", () => {
  it("names what a change does to an HSN, in words", () => {
    expect(changeStatusBadge("CHANGE")).toMatchObject({ label: "Will change", tint: "blue" });
    expect(changeStatusBadge("NEW").label).toBe("New rate");
    expect(changeStatusBadge("SAME").label).toBe("Already this rate");
    expect(changeStatusBadge("LATER_RATE").hint).toContain("End or remove it first");
    expect(changeStatusBadge("X").label).toBe("Unknown");
    expect([canApply("CHANGE"), canApply("NEW"), canApply("SAME"), canApply("LATER_RATE")]).toEqual([true, true, false, false]);
  });

  it("lists the HSNs that can't take a change", () => {
    expect(refusedHsns([{ hsn: "3004", status: "CHANGE" }, { hsn: "3003", status: "SAME" }, { hsn: "3005", status: "LATER_RATE" }])).toEqual(["3003", "3005"]);
    expect(refusedHsns(undefined)).toEqual([]);
  });

  it("writes the rate move without arithmetic", () => {
    expect(rateMoveText("2.25", "0.00", "6.75", "0.00")).toBe("2.25% → 6.75%");
    expect(rateMoveText(undefined, undefined, "6.75", "1.10")).toBe("No rate → 6.75% + 1.10% cess");
    expect(hsnCountText(1)).toBe("1 HSN code");
    expect(hsnCountText(3)).toBe("3 HSN codes");
  });

  it("turns the form into the request", () => {
    expect(emptyRateChangeForm("2026-12-05")).toEqual({ hsnText: "", taxRateId: "", effectiveFrom: "2026-12-05", notes: "" });
    expect(formToRateChangeRequest({ hsns: ["1234"], taxRateId: "r", effectiveFrom: "2026-12-20", notes: "" })).toEqual({ hsns: ["1234"], taxRateId: "r", effectiveFrom: "2026-12-20" });
    expect(formToRateChangeRequest({ hsns: ["1234"], taxRateId: "r", effectiveFrom: "2026-12-20", notes: "N" }).notes).toBe("N");
  });
});
