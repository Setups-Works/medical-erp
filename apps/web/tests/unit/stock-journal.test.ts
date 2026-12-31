import { describe, expect, it } from "vitest";
import { stockJournalFormFor } from "@marunthagam/validation";

const good = {
  branchId: "b",
  takes: [{ batchId: "x", qty: "1" }],
  makes: [{ itemId: "i", batchNo: "B1", expiry: "2030-01-31", mrp: "2.5", qty: "10" }],
};

describe("stock journal form", () => {
  it("accepts a repack", () => expect(stockJournalFormFor().safeParse(good).success).toBe(true));
  it("refuses a zero quantity and an empty side", () => {
    expect(stockJournalFormFor().safeParse({ ...good, takes: [{ batchId: "x", qty: "0" }] }).success).toBe(false);
    expect(stockJournalFormFor().safeParse({ ...good, makes: [] }).success).toBe(false);
  });
});
