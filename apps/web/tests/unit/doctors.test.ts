import { describe, expect, it } from "vitest";
import { clinicText, doctorSearchTerm, doctorSubtitle, doctorToForm, formToDoctorRequest, registrationText } from "@/features/compliance/utils";

const doctor = { id: "1", name: "Dr. Test", qualification: "MBBS", specialisation: "General medicine", regNo: "TEST-1", councilState: "33", councilStateName: "Tamil Nadu", clinic: "Test Clinic", city: "Chennai", active: true, version: 0 };

describe("doctor master helpers (PTY-05, PTY-32)", () => {
  it("searches only from two characters", () => {
    expect(doctorSearchTerm(" a ")).toBeUndefined();
    expect(doctorSearchTerm(" an ")).toBe("an");
  });

  it("describes a doctor, with dashes for what isn't recorded", () => {
    expect(registrationText(doctor)).toBe("TEST-1 · Tamil Nadu");
    expect(doctorSubtitle(doctor)).toBe("MBBS · General medicine");
    expect(clinicText(doctor)).toBe("Test Clinic, Chennai");
    expect(registrationText({ name: "Dr. Test" })).toBe("—");
    expect(clinicText({ name: "Dr. Test" })).toBe("—");
  });

  it("leaves empty fields out of the request", () => {
    const body = formToDoctorRequest(doctorToForm({ name: "Dr. Test" }));
    expect(JSON.parse(JSON.stringify(body))).toEqual({ name: "Dr. Test", active: true });
  });
});
