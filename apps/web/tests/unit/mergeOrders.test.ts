import { describe, expect, it } from "vitest";
import { groupByOrder, orderIdsFrom, pendingByMedicine, receiveOrdersHref } from "@/features/purchase/mergeUtils";

const line = (orderId: string, itemId: string, pendingQty: string) => ({ orderId, orderNo: `PO-${orderId}`, itemId, itemName: `Medicine ${itemId}`, pendingQty });

describe("merge purchase orders helpers (PUR-19)", () => {
  it("groups lines by order, keeping their order", () => {
    expect(groupByOrder([line("1", "a", "1"), line("2", "a", "2"), line("1", "b", "3")]).map((o) => [o.orderId, o.lines.length])).toEqual([["1", 2], ["2", 1]]);
  });

  it("adds up what is pending of each medicine exactly", () => {
    expect(pendingByMedicine([line("1", "a", "10.000"), line("2", "a", "0.100"), line("2", "a", "0.200"), line("2", "b", "5.000")])).toEqual([
      { itemId: "a", itemName: "Medicine a", qty: "10.3" },
      { itemId: "b", itemName: "Medicine b", qty: "5" },
    ]);
  });

  it("carries the chosen orders in the address", () => {
    expect(receiveOrdersHref(["x", "y"])).toBe("/purchase/grn/new/?orders=x,y");
    expect(orderIdsFrom("x,y,,x")).toEqual(["x", "y"]);
    expect(orderIdsFrom(null)).toEqual([]);
  });
});
