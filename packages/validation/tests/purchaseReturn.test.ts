import { describe, expect, it } from "vitest";
import { purchaseReturnFormFor } from "../src/purchaseReturn";

const line = { batchId: "b1", itemName: "Sample medicine", batchNo: "B1", onHand: "10", qty: "2.5", rate: "12.5" };
const draft = { supplierId: "s1", branchId: "br1", reason: "EXPIRED", notes: "", lines: [line] };
const messages = (value: unknown) => purchaseReturnFormFor({ maxLines: 2 }).safeParse(value).error?.issues.map((i) => i.message) ?? [];

describe("draft purchase return form", () => {
  it("accepts a draft within the batch's stock", () => {
    expect(messages(draft)).toEqual([]);
  });

  it("refuses a zero quantity or rate and more than is on hand", () => {
    expect(messages({ ...draft, lines: [{ ...line, qty: "0" }] })).toHaveLength(1);
    expect(messages({ ...draft, lines: [{ ...line, rate: "0" }] })).toHaveLength(1);
    expect(messages({ ...draft, lines: [{ ...line, qty: "10.001" }] })).toEqual(["Batch B1 has only 10 in stock."]);
  });

  it("needs a line and respects the maximum", () => {
    expect(messages({ ...draft, lines: [] })).toEqual(["Add at least one batch to the return."]);
    expect(messages({ ...draft, lines: [line, line, line] })).toHaveLength(1);
  });
});
