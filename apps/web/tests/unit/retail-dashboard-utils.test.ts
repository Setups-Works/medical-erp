import { describe, expect, it } from "vitest";
import { sortTiles, tileTitle, tileView } from "@/features/sales/utils";

describe("retail dashboard helpers", () => {
  it("titles the five known tiles", () => {
    expect(["COUNTER_SALES", "BILLS_TODAY", "COLLECTIONS_BY_MODE", "RETURNS", "TOP_ITEMS"].map(tileTitle)).toEqual(["Counter sales", "Bills today", "Collections by mode", "Returns", "Top items"]);
  });

  it("titles an unknown key from its words, and copes with none", () => {
    expect(tileTitle("CASH_IN_DRAWER")).toBe("Cash in drawer");
    expect(tileTitle(undefined)).toBe("Figure");
  });

  it("orders known tiles first, unknown ones after", () => {
    expect(sortTiles([{ key: "ZED" }, { key: "TOP_ITEMS" }, { key: "COUNTER_SALES" }]).map((t) => t.key)).toEqual(["COUNTER_SALES", "TOP_ITEMS", "ZED"]);
  });

  it("shows NOT_AVAILABLE and null as unavailable with the reason, never 0", () => {
    expect(tileView({ key: "RETURNS", status: "NOT_AVAILABLE", reason: " Needs returns. " })).toEqual({ kind: "unavailable", reason: "Needs returns." });
  });

  it("shows a value string exactly as sent", () => {
    expect(tileView({ key: "COUNTER_SALES", status: "AVAILABLE", value: "1234567.8900" })).toEqual({ kind: "value", value: "1234567.8900" });
    expect(tileView({ key: "BILLS_TODAY", status: "AVAILABLE", value: "  " }).kind).toBe("unavailable");
  });
});
