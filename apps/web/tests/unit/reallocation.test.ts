import { describe, expect, it } from "vitest";
import { reasonText } from "@/features/reallocation/utils";

describe("reallocation wording (INV-22)", () => {
  it("says why a short-expiry batch moves to a branch that sells it", () => {
    expect(reasonText({ reason: "SHORT_EXPIRY", toBranchName: "Outlet B", soldPerDayTo: "3.00", daysToExpiry: 40 }, 90)).toBe("Expires in 40 days and is not selling fast enough here. Outlet B sells about 3.00 a day and is short of it.");
  });
  it("says non-moving stock goes back to the warehouse when nobody sells it", () => {
    expect(reasonText({ reason: "NON_MOVING", toWarehouse: true }, 90)).toBe("Has not sold here for 90 days. No branch sells it, so it goes back to the warehouse.");
  });
});
