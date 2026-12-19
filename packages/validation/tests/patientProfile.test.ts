import { describe, expect, it } from "vitest";
import { customerHealthForm, partyInterestForm } from "../src/customerHealth";

// Made-up values only: these tests check the shape rules.
const ok = { gender: "NOT_SAID", birthYear: "", birthDate: "", allergies: "", chronicConditions: "", regularDoctor: "", abhaNumber: "", consent: false };
const health = (v: Partial<typeof ok>) => customerHealthForm.safeParse({ ...ok, ...v });

describe("customerHealthForm", () => {
  it("takes an ABHA number as 14 digits with optional spaces or hyphens", () => {
    expect(health({ abhaNumber: "12-3456-7890-1234" }).success).toBe(true);
    expect(health({ abhaNumber: "1234 5678 9012 34" }).success).toBe(true);
    expect(health({ abhaNumber: "1234" }).success).toBe(false);
  });
  it("keeps the date of birth and the birth year in step", () => {
    expect(health({ birthDate: "1975-03-09", birthYear: "1975" }).success).toBe(true);
    expect(health({ birthDate: "1975-03-09", birthYear: "1980" }).success).toBe(false);
    expect(health({ birthDate: "1800-01-01" }).success).toBe(false);
  });
  it("limits the free-text fields", () => {
    expect(health({ chronicConditions: "x".repeat(501) }).success).toBe(false);
    expect(health({ regularDoctor: "x".repeat(121) }).success).toBe(false);
  });
});

describe("partyInterestForm", () => {
  it("takes a rate and a basis together or not at all", () => {
    expect(partyInterestForm.safeParse({ ratePct: "12", basis: "SIMPLE_365" }).success).toBe(true);
    expect(partyInterestForm.safeParse({ ratePct: "", basis: "" }).success).toBe(true);
    expect(partyInterestForm.safeParse({ ratePct: "12", basis: "" }).success).toBe(false);
  });
  it("bounds the rate above 0 and up to 100", () => {
    expect(partyInterestForm.safeParse({ ratePct: "0", basis: "SIMPLE_365" }).success).toBe(false);
    expect(partyInterestForm.safeParse({ ratePct: "100.5", basis: "SIMPLE_365" }).success).toBe(false);
  });
});
