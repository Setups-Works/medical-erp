import { describe, expect, it } from "vitest";
import { chunks, linesForAi, proposalToForm } from "@/features/purchase/onboardUtils";

const TABLE = [
  ["Code", "Product", "Pack", "Batch", "Exp", "Qty", "PTR", "MRP", "HSN"],
  ["E1", "Examplol 5", "10s", "B1", "12/27", "3", "20.00", "30.00", "30049099"],
  ["E2", "x".repeat(250), "", "B2", "12/27", "3", "20.00", "30.00", ""],
  ["", "", "", "B3", "12/27", "1", "2.00", "3.00", ""],
];
const COLUMNS = { supplierCode: "Code", itemName: "Product", batchNo: "Batch", expiry: "Exp", qty: "Qty", rate: "PTR", mrp: "MRP" };

describe("medicine onboarding from a bill (MKT-09)", () => {
  it("sends the lines without batch, expiry, quantity and prices, cut to size, and skips empty ones", () => {
    const { headings, lines } = linesForAi(TABLE, COLUMNS, [2, 3, 4]);
    expect(headings).toEqual(["Code", "Product", "Pack", "HSN"]);
    expect(lines[0]).toEqual({ row: 2, cells: ["E1", "Examplol 5", "10s", "30049099"] });
    expect(lines[1]!.cells[1]).toHaveLength(200);
    expect(lines).toHaveLength(2);
  });

  it("splits the lines into questions", () => {
    expect(chunks([1, 2, 3, 4, 5], 2)).toEqual([[1, 2], [3, 4], [5]]);
    expect(chunks([1], 0)).toEqual([[1]]);
    expect(chunks([], 3)).toEqual([]);
  });

  it("fills the form from a proposal, keeps what was guessed apart, and never sets schedule or prescription", () => {
    const { values, guessed } = proposalToForm("EXAMPLOL 5", { row: 2, name: "Examplol 5 Tablet", composition: "Examplol 5 mg", manufacturer: "Example Labs", hsnCode: "30049099", guessed: ["composition", "manufacturer"] });
    expect(values).toMatchObject({ name: "Examplol 5 Tablet", composition: "Examplol 5 mg", manufacturerName: "Example Labs", hsnCode: "30049099", schedule: "", rxRequired: "UNSET" });
    expect(guessed).toEqual(["composition", "manufacturerName"]);
  });

  it("without a proposal keeps only the printed name", () => {
    const { values, guessed } = proposalToForm("  Examplol 5 ", undefined);
    expect(values.name).toBe("Examplol 5");
    expect(values.composition).toBe("");
    expect(guessed).toEqual([]);
  });
});
