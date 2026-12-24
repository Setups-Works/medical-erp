import { describe, expect, it } from "vitest";
import { BARCODE_CHECK_MESSAGE, BARCODE_SHAPE_MESSAGE, barcodeKind, barcodeProblem, gs1CheckDigit, itemAddForm, type ItemAddForm } from "../src";

const base: ItemAddForm = {
  name: "Paracip 650 Tablet", printName: "", marketedBy: "", code: "", brand: "", genericName: "", manufacturerName: "", department: "", nature: "GOODS",
  categoryId: "", therapeuticClassId: "", storageConditionId: "", shelfLifeMonths: "", warrantyMonths: "", barcodeEnabled: true, batchEnabled: true,
  remarks: "", composition: "", dosageForm: "", packType: "", packQuantity: "", packLabel: "", packUnitId: "", looseUnitId: "", schedule: "",
  rxRequired: "UNSET", hsnCode: "", taxRateId: "", taxInclusive: false, active: true, barcodes: [], generateBarcode: false, purchaseDiscountPct: "", saleDiscountPct: "", maxDiscountPct: "", minMarkupPct: "", maxMarkupPct: "", commissionPct: "", leadTimeDays: "", supplier1: "", supplier2: "", supplier3: "", defaultInWarehouseId: "", defaultOutWarehouseId: "",
};
const messages = (v: ItemAddForm) => {
  const r = itemAddForm.safeParse(v);
  return r.success ? [] : r.error.issues.map((i) => `${i.path.join(".")}: ${i.message}`);
};

describe("barcodes (same rules as BarcodeRules in marunthagam-api)", () => {
  it("reads the kind and checks the GS1 digit", () => {
    expect(barcodeKind("4006381333931")).toBe("EAN13");
    expect(barcodeKind("96385074")).toBe("EAN8");
    expect(barcodeKind("036000291452")).toBe("UPCA");
    expect(barcodeKind("10012345678902")).toBe("GTIN14");
    expect(barcodeKind("2000000000015")).toBe("INTERNAL");
    expect(barcodeKind("SUP-77")).toBe("OTHER");
    expect(barcodeKind("1234567890")).toBe("OTHER");
    expect(gs1CheckDigit("200000000001")).toBe(5);
  });
  it("gives the API's messages", () => {
    expect(barcodeProblem("4006381333931")).toBeNull();
    expect(barcodeProblem(" sup-77 ")).toBeNull();
    expect(barcodeProblem("4006381333932")).toBe(BARCODE_CHECK_MESSAGE);
    expect(barcodeProblem("ab")).toBe(BARCODE_SHAPE_MESSAGE);
    expect(barcodeProblem("  ")).toBe("Scan or type the barcode.");
  });
});

describe("itemAddForm", () => {
  it("needs only a name", () => {
    expect(messages(base)).toEqual([]);
    expect(messages({ ...base, name: " " })).toEqual(["name: Enter the medicine name."]);
  });
  it("checks the field patterns", () => {
    expect(messages({ ...base, code: "a b", hsnCode: "123", packQuantity: "0", shelfLifeMonths: "0" })).toEqual([
      "code: Use letters, digits, / _ or - only.",
      "shelfLifeMonths: Enter whole months from 1 to 600.",
      "packQuantity: Pack quantity must be more than zero.",
      "hsnCode: HSN codes have 4, 6 or 8 digits.",
    ]);
    expect(messages({ ...base, shelfLifeMonths: "600", warrantyMonths: "601" })).toEqual(["warrantyMonths: Enter whole months from 1 to 600."]);
  });
  it("keeps pharma batch-enabled and the units sensible", () => {
    expect(messages({ ...base, department: "PHARMA", batchEnabled: false })).toEqual(["batchEnabled: Pharma medicines are always tracked by batch."]);
    expect(messages({ ...base, department: "FMCG", batchEnabled: false })).toEqual([]);
    expect(messages({ ...base, looseUnitId: "u1" })).toEqual(["packUnitId: Choose the pack unit before the loose unit."]);
    expect(messages({ ...base, packUnitId: "u1", looseUnitId: "u1" })).toEqual(["looseUnitId: The loose unit must be different from the pack unit."]);
  });
  it("checks each barcode and repeats", () => {
    expect(messages({ ...base, barcodes: [{ code: "4006381333932" }] })).toEqual([`barcodes.0.code: ${BARCODE_CHECK_MESSAGE}`]);
    expect(messages({ ...base, barcodes: [{ code: "SUP-1" }, { code: "sup-1" }] })).toEqual(["barcodes.1.code: The barcode sup-1 is listed twice."]);
  });
});
