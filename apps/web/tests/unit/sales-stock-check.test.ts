import { describe, expect, it } from "vitest";
import { overStock } from "@/features/sales/stockCheck";

const picked = { a: { itemName: "Med", batchNo: "B1", onHand: "10", label: "Med · B1" } };

describe("overStock", () => {
  it("adds up the lines of one batch", () => {
    expect(overStock([{ batchId: "a", qty: "6" }, { batchId: "a", qty: "5" }], picked)).toEqual(["", "Only 10 in stock in batch B1."]);
  });
  it("ignores unknown batches and unfinished quantities", () => {
    expect(overStock([{ batchId: "x", qty: "99" }, { batchId: "a", qty: "" }], picked)).toEqual(["", ""]);
  });
});
