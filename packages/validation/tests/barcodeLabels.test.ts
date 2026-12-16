import { describe, expect, it } from "vitest";
import { barcodeLabelForm, labelCountProblem, parseLabelCount } from "../src/barcodeLabels";

const ok = { itemId: "i1", barcode: "4006381333931", sizeCode: "STANDARD_50X25", fields: ["NAME"], count: "12" };

describe("parseLabelCount", () => {
  it("accepts whole numbers from 1 to the limit", () => {
    expect(parseLabelCount("1", 200)).toBe(1);
    expect(parseLabelCount(" 200 ", 200)).toBe(200);
  });
  it("refuses zero, over the limit, decimals, signs and words", () => {
    for (const bad of ["0", "201", "2.5", "-3", "+3", "ten", "", "1e2"]) expect(parseLabelCount(bad, 200)).toBeNull();
  });
  it("uses the limit it is given", () => {
    expect(parseLabelCount("50", 40)).toBeNull();
    expect(parseLabelCount("40", 40)).toBe(40);
  });
});

describe("labelCountProblem", () => {
  it("says what is wrong in the API's words", () => {
    expect(labelCountProblem("", 200)).toBe("Enter how many labels to print.");
    expect(labelCountProblem("0", 200)).toBe("Enter a whole number of labels from 1 to 200.");
    expect(labelCountProblem("12", 200)).toBeNull();
  });
});

describe("barcodeLabelForm", () => {
  const form = barcodeLabelForm(200);
  it("turns the count text into a number", () => {
    const r = form.parse(ok);
    expect(r.count).toBe(12);
  });
  it("needs the medicine, barcode, size and at least one field", () => {
    const r = form.safeParse({ ...ok, itemId: " ", barcode: "", sizeCode: "", fields: [] });
    expect(r.success).toBe(false);
    expect(r.error?.issues.map((i) => i.message)).toEqual([
      "Choose the medicine.",
      "Choose the barcode to print.",
      "Choose a label size.",
      "Choose at least one thing to show on the label.",
    ]);
  });
  it("reports a count over the job limit", () => {
    const r = form.safeParse({ ...ok, count: "201" });
    expect(r.success).toBe(false);
    expect(r.error?.issues[0]?.message).toBe("Enter a whole number of labels from 1 to 200.");
  });
});
