import { describe, expect, it } from "vitest";
import { addOne, createScanGate, matchLines, parseScan } from "@/features/counts/scan";

const GS = String.fromCharCode(29);

describe("parseScan (MOB-05)", () => {
  it("takes a plain code as it is", () => {
    expect(parseScan(" 8901234567890 ")).toEqual({ codes: ["8901234567890"] });
    expect(parseScan("  ")).toBeNull();
  });
  it("reads GTIN, expiry and batch from a GS1 square, with or without brackets", () => {
    const want = { codes: ["08901234567890", "8901234567890"], batchNo: "AB12", expiryMonth: "2027-06" };
    expect(parseScan("(01)08901234567890(17)270630(10)AB12(21)X9")).toEqual(want);
    expect(parseScan(`]d20108901234567890172706301 0AB12`.replace(" ", ""))).toEqual(want);
    expect(parseScan(`${GS}010890123456789010AB12${GS}17270630`)).toEqual(want);
  });
});

describe("matchLines", () => {
  const lines = [
    { id: "1", itemId: "p", batchNo: "AB 12", expiry: "2027-06-30" },
    { id: "2", itemId: "p", batchNo: "CD34", expiry: "2028-01-31" },
    { id: "3", itemId: "c", batchNo: "AB12", expiry: "2027-06-30" },
  ];
  it("offers every batch of the medicine when the code names none", () => {
    expect(matchLines(lines, "p", { codes: [] }).map((l) => l.id)).toEqual(["1", "2"]);
  });
  it("picks the printed batch, and nothing rather than another batch", () => {
    expect(matchLines(lines, "p", { codes: [], batchNo: "ab12" }).map((l) => l.id)).toEqual(["1"]);
    expect(matchLines(lines, "p", { codes: [], batchNo: "ZZ" })).toEqual([]);
  });
});

describe("counting", () => {
  it("adds one pack, keeping a loose quantity exact", () => {
    expect(addOne(undefined)).toBe("1");
    expect(addOne("7")).toBe("8");
    expect(addOne("0.1")).toBe("1.1");
    expect(addOne("abc")).toBe("1");
  });
  it("counts a label once while it stays in view", () => {
    const gate = createScanGate(1000);
    expect(gate("a", 0)).toBe(true);
    expect(gate("a", 250)).toBe(false);
    expect(gate("a", 900)).toBe(false);
    expect(gate("a", 2000)).toBe(true);
  });
});
