import { describe, expect, it } from "vitest";
import { packText, rangeLabel, scheduleBadge, searchTerm } from "@/features/catalog/utils";

describe("medicine list utils", () => {
  it("sends a search only once it is 2+ letters, tidied", () => {
    expect(searchTerm("")).toBeUndefined();
    expect(searchTerm(" p ")).toBeUndefined();
    expect(searchTerm("  para   650 ")).toBe("para 650");
  });

  it("shows the pack the way the shelf reads it", () => {
    expect(packText({ packType: "Strip", packQuantity: "15", packLabel: "strip of 15 tablets" })).toBe("Strip of 15");
    expect(packText({ packType: "Bottle" })).toBe("Bottle");
    expect(packText({ packLabel: "bottle of 100 ml syrup" })).toBe("bottle of 100 ml syrup");
    expect(packText({})).toBe("");
  });

  it("flags a medicine whose schedule isn't confirmed yet", () => {
    expect(scheduleBadge({})).toEqual({ label: "Schedule not set", tint: "amber" });
    expect(scheduleBadge({ schedule: "H", scheduleLabel: "Schedule H" })).toEqual({ label: "Schedule H", tint: "violet" });
    expect(scheduleBadge({ schedule: "OTC", scheduleLabel: "OTC (no prescription)" }).tint).toBe("slate");
  });

  it("describes the page in view", () => {
    expect(rangeLabel(0, 50, 0)).toBe("No medicines");
    expect(rangeLabel(1, 50, 120)).toBe("Showing 51–100 of 120");
  });
});
