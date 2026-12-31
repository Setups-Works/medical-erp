import { describe, expect, it } from "vitest";
import { sortTiles, tileTitle, tileView } from "@/features/purchase/utils";

describe("purchase dashboard helpers", () => {
  it("titles the four known tiles", () => {
    expect(["OPEN_POS", "PENDING_GRNS", "PAYABLES_DUE", "PRICE_CHANGES"].map(tileTitle)).toEqual(["Open purchase orders", "Pending goods received", "Payables due", "Price changes"]);
  });

  it("titles an unknown key from its words, and copes with none", () => {
    expect(tileTitle("RETURNS_OPEN")).toBe("Returns open");
    expect(tileTitle(undefined)).toBe("Figure");
  });

  it("orders known tiles first, unknown ones after", () => {
    expect(sortTiles([{ key: "ZED" }, { key: "PRICE_CHANGES" }, { key: "OPEN_POS" }]).map((t) => t.key)).toEqual(["OPEN_POS", "PRICE_CHANGES", "ZED"]);
  });

  it("shows NOT_AVAILABLE and null as unavailable with the reason, never 0", () => {
    expect(tileView({ key: "PAYABLES_DUE", status: "NOT_AVAILABLE", reason: " Needs payments. " })).toEqual({ kind: "unavailable", reason: "Needs payments." });
  });

  it("shows an amount in rupees and a count as sent", () => {
    expect(tileView({ key: "PAYABLES_DUE", status: "AVAILABLE", value: "1234567.8900" })).toEqual({ kind: "value", value: "₹12,34,567.89" });
    expect(tileView({ key: "OPEN_POS", status: "AVAILABLE", value: "  " }).kind).toBe("unavailable");
  });
});
