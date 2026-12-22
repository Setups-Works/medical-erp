import { describe, expect, it } from "vitest";
import { dosageLabelForm } from "./dosageLabel";

const base = { patientName: "Test Patient", quantity: "10", dose: "1 tablet", frequency: "", timing: "", instructions: "", registerNo: "", externalUse: false };

describe("dosageLabelForm", () => {
  it("needs a patient and a dose, except for external use", () => {
    expect(dosageLabelForm.safeParse(base).success).toBe(true);
    expect(dosageLabelForm.safeParse({ ...base, patientName: " " }).success).toBe(false);
    expect(dosageLabelForm.safeParse({ ...base, dose: "" }).success).toBe(false);
    expect(dosageLabelForm.safeParse({ ...base, dose: "", externalUse: true }).success).toBe(true);
    expect(dosageLabelForm.safeParse({ ...base, instructions: "a".repeat(201) }).success).toBe(false);
  });
});
