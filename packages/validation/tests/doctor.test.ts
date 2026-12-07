import { describe, expect, it } from "vitest";
import { DOCTOR_MESSAGES, doctorForm, type DoctorForm } from "../src/doctor";

const empty: DoctorForm = { name: "", qualification: "", regNo: "", councilState: "", specialisation: "", clinic: "", phone: "", line1: "", line2: "", pincode: "", stateCode: "", district: "", city: "", active: true };
const errorsOf = (v: Partial<DoctorForm>) => {
  const r = doctorForm.safeParse({ ...empty, name: "Dr. Test", ...v });
  return r.success ? {} : Object.fromEntries(r.error.issues.map((i) => [i.path.join("."), i.message]));
};

describe("doctor form (PTY-05, PTY-32)", () => {
  it("needs only the name, and tidies it", () => {
    expect(doctorForm.parse({ ...empty, name: "  Dr.   Test " }).name).toBe("Dr. Test");
    expect(errorsOf({ name: "  " })).toEqual({ name: DOCTOR_MESSAGES.name });
  });

  it("takes the registration number and council together", () => {
    expect(errorsOf({ regNo: "TEST-1" })).toEqual({ councilState: DOCTOR_MESSAGES.councilState });
    expect(errorsOf({ councilState: "33" })).toEqual({ regNo: DOCTOR_MESSAGES.regNo });
    expect(errorsOf({ regNo: "TEST-1", councilState: "33" })).toEqual({});
  });

  it("asks for the whole address once it is started", () => {
    expect(errorsOf({ city: "Chennai" })).toEqual({ line1: DOCTOR_MESSAGES.line1, pincode: DOCTOR_MESSAGES.pincode, stateCode: DOCTOR_MESSAGES.stateCode });
    expect(errorsOf({ line1: "1 Test Street", pincode: "600001", stateCode: "33", city: "Chennai" })).toEqual({});
  });

  it("checks the mobile, PIN and lengths", () => {
    expect(errorsOf({ phone: "12345" })).toEqual({ phone: DOCTOR_MESSAGES.phone });
    expect(errorsOf({ phone: "9876500001" })).toEqual({});
    expect(errorsOf({ regNo: "x".repeat(41), councilState: "33" })).toHaveProperty("regNo");
  });
});
