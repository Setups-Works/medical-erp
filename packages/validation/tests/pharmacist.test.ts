import { describe, expect, it } from "vitest";
import { PHARMACIST_MESSAGES, pharmacistForm, type PharmacistForm } from "../src/pharmacist";

const empty: PharmacistForm = { name: "", regNo: "", councilState: "", qualification: "", phone: "", branchId: "", userId: "", validUntil: "", notes: "", active: true };
const valid: PharmacistForm = { ...empty, name: "Test Priya", regNo: "TNPC 1001", councilState: "33" };
const errorsOf = (v: Partial<PharmacistForm>) => {
  const r = pharmacistForm.safeParse({ ...valid, ...v });
  return r.success ? {} : Object.fromEntries(r.error.issues.map((i) => [i.path.join("."), i.message]));
};

describe("pharmacist form (CMP-04)", () => {
  it("needs the name, registration number and council, and tidies text", () => {
    expect(pharmacistForm.parse({ ...valid, name: "  Test   Priya " }).name).toBe("Test Priya");
    expect(errorsOf({ name: "  " })).toEqual({ name: PHARMACIST_MESSAGES.name });
    expect(errorsOf({ regNo: "" })).toEqual({ regNo: PHARMACIST_MESSAGES.regNo });
    expect(errorsOf({ councilState: "" })).toEqual({ councilState: PHARMACIST_MESSAGES.councilState });
    expect(errorsOf({})).toEqual({});
  });

  it("checks the mobile, the date and the lengths", () => {
    expect(errorsOf({ phone: "12345" })).toEqual({ phone: PHARMACIST_MESSAGES.phone });
    expect(errorsOf({ phone: "9876500001" })).toEqual({});
    expect(errorsOf({ validUntil: "2026-02-31" })).toEqual({ validUntil: PHARMACIST_MESSAGES.validUntil });
    expect(errorsOf({ validUntil: "31/12/2026" })).toEqual({ validUntil: PHARMACIST_MESSAGES.validUntil });
    expect(errorsOf({ validUntil: "2027-12-31" })).toEqual({});
    expect(errorsOf({ regNo: "x".repeat(41) })).toHaveProperty("regNo");
    expect(errorsOf({ qualification: "x".repeat(41) })).toHaveProperty("qualification");
    expect(errorsOf({ notes: "x".repeat(201) })).toHaveProperty("notes");
    expect(errorsOf({ name: "x".repeat(101) })).toHaveProperty("name");
  });
});
