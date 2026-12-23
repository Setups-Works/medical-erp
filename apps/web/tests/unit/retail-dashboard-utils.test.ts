import { describe, expect, it } from "vitest";
import { sortTiles, tileNote, tileTitle, tileView } from "@/features/sales/utils";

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

  it("shows a tile that isn't ready as unavailable, never 0", () => {
    expect(tileView({ key: "RETURNS", status: "NOT_AVAILABLE" })).toEqual({ kind: "unavailable" });
    expect(tileView({ key: "BILLS_TODAY", status: "READY", kind: "COUNT", value: "  " }).kind).toBe("unavailable");
  });

  it("groups money from its text, shows counts as sent and names a day without sales", () => {
    expect(tileView({ key: "COUNTER_SALES", status: "READY", kind: "MONEY", value: "1234567.89" })).toEqual({ kind: "value", value: "₹12,34,567.89" });
    expect(tileView({ key: "BILLS_TODAY", status: "READY", kind: "COUNT", value: "42" })).toEqual({ kind: "value", value: "42" });
    expect(tileView({ key: "TOP_ITEMS", status: "READY", kind: "TOP" })).toEqual({ kind: "value", value: "Nothing sold yet" });
  });

  it("notes how many bills and returns are behind the money", () => {
    expect(tileNote({ key: "COUNTER_SALES", count: 1 })).toBe("1 bill");
    expect(tileNote({ key: "RETURNS", count: 3 })).toBe("3 returns");
    expect(tileNote({ key: "BILLS_TODAY", count: 3 })).toBeUndefined();
  });
});
