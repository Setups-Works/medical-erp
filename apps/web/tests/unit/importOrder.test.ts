import { describe, expect, it } from "vitest";
import { inImportOrder } from "@/features/imports/utils";

describe("inImportOrder", () => {
  it("puts masters, stock, bills and balances in that order and unknown types last", () => {
    const order = inImportOrder([{ type: "other" }, { type: "ledger_openings" }, { type: "opening_stock" }, { type: "items" }, { type: "opening_bills" }]);
    expect(order.map((t) => t.type)).toEqual(["items", "opening_stock", "opening_bills", "ledger_openings", "other"]);
  });
});
