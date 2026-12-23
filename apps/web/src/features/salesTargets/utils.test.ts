import { describe, expect, it } from "vitest";
import { amountText, createBody, emptyTarget, plain, targetValues, updateBody } from "./utils";

describe("sales target helpers", () => {
  it("shows rupees and packs", () => {
    expect(amountText("1500.00", "VALUE")).toBe("₹1,500.00");
    expect(amountText("1500.00", "QTY")).toBe("1500 packs");
    expect(plain("80.50")).toBe("80.5");
    expect(plain("100")).toBe("100");
  });

  it("sends only the subject of the chosen kind, and slabs only with an incentive", () => {
    const v = { ...emptyTarget("2026-06-01", "2026-06-30"), scope: "AREA" as const, area: "Chennai", itemId: "old", target: "10", slabs: [{ fromPercent: "100", reward: "1" }] };
    expect(createBody(v)).toMatchObject({ scope: "AREA", area: "Chennai", itemId: undefined, salesmanId: undefined, incentiveType: undefined, slabs: [] });
    expect(updateBody({ ...v, incentiveType: "FIXED" }).slabs).toHaveLength(1);
  });

  it("opens a saved target in the form", () => {
    const v = targetValues({ scope: "COMPANY", name: "Demo Remedies", measure: "VALUE", target: "5000.00", from: "2026-06-01", to: "2026-06-30", slabs: [{ fromPercent: "80.00", reward: "1.50" }] });
    expect(v).toMatchObject({ manufacturerId: "Demo Remedies", target: "5000", incentiveType: "", slabs: [{ fromPercent: "80", reward: "1.5" }] });
  });
});
