import { describe, expect, it } from "vitest";
import { noBillReturnFormFor } from "../src/noBillReturn";

const line = { batchId: "b1", itemName: "Sample Tablet", batchNo: "B-1", available: "8.0000", refundEach: "11.2000", qty: "2", restockState: "PENDING" };
const good = { customerName: "Test Customer", reasonCode: "WRONG_ITEM", notes: "", sealed: true, lines: [line] };
const messages = (v: unknown, limits = {}) => noBillReturnFormFor(limits).safeParse(v).error?.issues.map((i) => i.message) ?? [];

describe("return without the bill (RET-09)", () => {
  it("accepts a sealed pack with a name and a reason", () => expect(messages(good)).toEqual([]));
  it("asks for the name, the reason, the seal and a line", () => {
    expect(messages({ customerName: " ", reasonCode: "", notes: "", sealed: false, lines: [] })).toHaveLength(4);
  });
  it("refuses more than was sold, zero and a badly typed quantity", () => {
    expect(messages({ ...good, lines: [{ ...line, qty: "9" }] })).toEqual(["Only 8 can come back without the bill."]);
    for (const qty of ["", "0", "0.0000", "1.23456", "-1", "x"]) expect(messages({ ...good, lines: [{ ...line, qty }] })).toHaveLength(1);
  });
  it("keeps to the limits the API gives", () => {
    expect(messages({ ...good, lines: [line, line] }, { maxLines: 1 })[0]).toContain("at most 1 lines");
    expect(messages({ ...good, notes: "abc" }, { notesMaxLength: 2 })[0]).toContain("2 characters");
  });
});
