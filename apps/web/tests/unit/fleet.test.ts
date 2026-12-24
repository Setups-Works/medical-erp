import { describe, expect, it } from "vitest";
import { fleetShiftForm, fleetZoneForm, pincodeList } from "@marunthagam/validation";
import { daysText, paperState, successText } from "@/features/delivery/fleet";

describe("fleet", () => {
  it("says days in words", () => {
    expect(daysText([1, 2, 3, 4, 5, 6, 7])).toBe("Every day");
    expect(daysText([5, 3, 4, 1, 2])).toBe("Mon to Fri");
    expect(daysText([1, 3])).toBe("Mon, Wed");
  });
  it("warns about papers that end", () => {
    expect(paperState("2026-12-22", "2026-12-23")?.label).toBe("ended");
    expect(paperState("2026-12-23", "2026-12-23")?.label).toBe("ends soon");
    expect(paperState("2027-06-01", "2026-12-23")).toBeNull();
    expect(paperState(undefined, "2026-12-23")).toBeNull();
  });
  it("counts success only when there were trips", () => {
    expect(successText(38, 2)).toBe("95%");
    expect(successText(0, 0)).toBeNull();
  });
  it("checks PIN codes and shift times", () => {
    expect(pincodeList("600001, 600002\n600001")).toEqual(["600001", "600002"]);
    const zone = { name: "Near", pincodes: "600001", charge: "20", freeFrom: "", active: true };
    expect(fleetZoneForm.safeParse(zone).success).toBe(true);
    expect(fleetZoneForm.safeParse({ ...zone, pincodes: "60001" }).success).toBe(false);
    const shift = { name: "Night", startsAt: "20:00", endsAt: "02:00", days: [1], active: true };
    expect(fleetShiftForm.safeParse(shift).success).toBe(true);
    expect(fleetShiftForm.safeParse({ ...shift, endsAt: "20:00" }).success).toBe(false);
  });
});
