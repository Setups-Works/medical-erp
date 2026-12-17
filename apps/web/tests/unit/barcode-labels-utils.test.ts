import { describe, expect, it } from "vitest";
import { labelData, sizeMm, symbolNote } from "@/features/catalog/labelUtils";

describe("labelData", () => {
  it("uses the app's date and money formats and leaves the batch parts empty without a batch", () => {
    const withBatch = labelData({ name: "Paracip 650 Tablet", pack: "Strip of 15", code: "4006381333931", batch: { batchNo: "B123", expiryDate: "2027-11-30", mrp: "42.5000" } });
    expect(withBatch).toMatchObject({ batchNo: "B123", expiry: "30 Nov 2027", mrp: "₹42.50", pack: "Strip of 15" });
    const without = labelData({ name: "X", pack: "", code: "SUP-1", batch: null });
    expect(without).toMatchObject({ batchNo: "", expiry: "", mrp: "" });
  });
});

describe("symbolNote", () => {
  it("says EAN-13 only for a valid 13-digit code", () => {
    expect(symbolNote("4006381333931")).toBe("Drawn as EAN-13.");
    expect(symbolNote("4006381333932")).toContain("Code 128");
    expect(symbolNote("SUP-77")).toContain("Code 128");
  });
});

describe("sizeMm", () => {
  it("reads the API's millimetre strings and refuses anything else", () => {
    expect(sizeMm({ widthMm: "50", heightMm: "25" })).toEqual({ w: 50, h: 25 });
    expect(sizeMm({ widthMm: "0", heightMm: "25" })).toBeNull();
    expect(sizeMm({ widthMm: "x", heightMm: "25" })).toBeNull();
    expect(sizeMm(undefined)).toBeNull();
  });
});
