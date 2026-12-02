import { describe, expect, it } from "vitest";
import { sortTiles, tileTitle, tileView } from "@/features/inventory/utils";

describe("inventory dashboard helpers", () => {
  it("titles the six known tiles", () => {
    expect(["STOCK_VALUE", "LOW_STOCK", "NEAR_EXPIRY", "EXPIRED", "DEAD_STOCK", "PENDING_GRNS"].map(tileTitle)).toEqual([
      "Stock value",
      "Low stock",
      "Near expiry",
      "Expired",
      "Dead stock",
      "Pending GRNs",
    ]);
  });

  it("titles an unknown key from its words, and copes with none", () => {
    expect(tileTitle("EXPIRING_SOON")).toBe("Expiring soon");
    expect(tileTitle(undefined)).toBe("Figure");
    expect(tileTitle("")).toBe("Figure");
  });

  it("orders known tiles first, unknown ones after", () => {
    const sorted = sortTiles([{ key: "ZED" }, { key: "PENDING_GRNS" }, { key: "STOCK_VALUE" }]);
    expect(sorted.map((t) => t.key)).toEqual(["STOCK_VALUE", "PENDING_GRNS", "ZED"]);
  });

  it("shows NOT_AVAILABLE and null as unavailable with the reason, never 0", () => {
    expect(tileView({ key: "LOW_STOCK", status: "NOT_AVAILABLE", reason: " Needs the ledger. " })).toEqual({ kind: "unavailable", reason: "Needs the ledger." });
    expect(tileView({ key: "LOW_STOCK", status: "NOT_AVAILABLE" })).toEqual({ kind: "unavailable", reason: undefined });
  });

  it("shows a value string exactly as sent, even for an unknown status", () => {
    expect(tileView({ key: "STOCK_VALUE", status: "AVAILABLE", value: "1234567.8900" })).toEqual({ kind: "value", value: "1234567.8900" });
    expect(tileView({ key: "EXPIRED", status: "SOMETHING_NEW", value: "0" })).toEqual({ kind: "value", value: "0" });
  });

  it("treats a blank value as unavailable", () => {
    expect(tileView({ key: "EXPIRED", status: "AVAILABLE", value: "  " }).kind).toBe("unavailable");
  });
});
