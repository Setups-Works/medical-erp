import { describe, expect, it } from "vitest";
import { prescriptionAccess, prescriptionCapture } from "../src/prescriptions";

const valid = {
  branchId: "0190c3f0-2b20-7000-8000-000000000001",
  schedule: "H",
  patientName: "Synthetic Patient",
};

describe("prescription capture validation", () => {
  it("accepts a minimal prescription without an invoice link", () => {
    expect(prescriptionCapture.safeParse(valid).success).toBe(true);
  });

  it("accepts an invoice ID alone but not an invoice number without an invoice", () => {
    expect(prescriptionCapture.safeParse({ ...valid, invoiceId: "0190c3f0-2b20-7000-8000-000000000002" }).success).toBe(true);
    expect(prescriptionCapture.safeParse({ ...valid, invoiceNumber: "INV-1" }).success).toBe(false);
  });

  it("accepts a doctor ID or none and rejects free text", () => {
    expect(prescriptionCapture.safeParse({ ...valid, doctorId: "0190c3f0-2b20-7000-8000-000000000003" }).success).toBe(true);
    expect(prescriptionCapture.safeParse({ ...valid, doctorId: "" }).success).toBe(true);
    expect(prescriptionCapture.safeParse({ ...valid, doctorId: "Dr Rao" }).success).toBe(false);
  });

  it("rejects invalid IDs, blank patients, and overlong patient names", () => {
    expect(prescriptionCapture.safeParse({ ...valid, branchId: "bad" }).success).toBe(false);
    expect(prescriptionCapture.safeParse({ ...valid, patientName: " " }).success).toBe(false);
    expect(prescriptionCapture.safeParse({ ...valid, patientName: "x".repeat(121) }).success).toBe(false);
  });
});

describe("prescription access purpose validation", () => {
  it("accepts a closed purpose code and rejects free text", () => {
    expect(prescriptionAccess.safeParse({ purpose: "DISPENSING" }).success).toBe(true);
    expect(prescriptionAccess.safeParse({ purpose: "For my friend" }).success).toBe(false);
  });
});

describe("prescription register particulars", () => {
  const line = { drugName: "Synthetic Tablet", quantity: "10", manufacturer: "Synthetic Maker", batchNo: "B-TEST-1", expiryDate: "2027-12-31" };

  it("accepts an address and complete supply lines, or neither", () => {
    expect(prescriptionCapture.safeParse({ ...valid, patientAddress: "7 Synthetic Lane", lines: [line] }).success).toBe(true);
    expect(prescriptionCapture.safeParse({ ...valid, patientAddress: "", lines: [] }).success).toBe(true);
  });

  it("needs every particular on a line", () => {
    for (const key of ["drugName", "manufacturer", "batchNo", "expiryDate"] as const) {
      expect(prescriptionCapture.safeParse({ ...valid, lines: [{ ...line, [key]: "" }] }).success).toBe(false);
    }
  });

  it("limits the quantity, address and number of lines", () => {
    for (const quantity of ["0", "-1", "1.23456", "abc", "1000001"]) {
      expect(prescriptionCapture.safeParse({ ...valid, lines: [{ ...line, quantity }] }).success).toBe(false);
    }
    expect(prescriptionCapture.safeParse({ ...valid, lines: [{ ...line, quantity: "0.5" }] }).success).toBe(true);
    expect(prescriptionCapture.safeParse({ ...valid, patientAddress: "x".repeat(301) }).success).toBe(false);
    expect(prescriptionCapture.safeParse({ ...valid, lines: Array.from({ length: 51 }, () => line) }).success).toBe(false);
  });
});
