import { describe, expect, it } from "vitest";
import { ApiError } from "@marunthagam/api-client";
import { endDateForm, hsnRateForm, taxRateForm } from "@marunthagam/validation";
import {
  activeParam,
  endBeforeStart,
  formToEndDateRequest,
  formToNewHsnRateRequest,
  formToNewTaxRateRequest,
  hsnSearchTerm,
  inUseText,
  percentText,
  periodText,
  problemField,
  rateLabel,
  rateState,
  registrationName,
  stateBadge,
  stateText,
  todayIso,
} from "@/features/gst/utils";

// Percentages here are synthetic placeholders, not statutory rates.
describe("rateState", () => {
  const today = "2026-06-15";
  it("is active inside the period and on its edges", () => {
    expect(rateState({ validFrom: "2026-01-01" }, today)).toBe("ACTIVE");
    expect(rateState({ validFrom: "2026-06-15", validTo: "2026-06-15" }, today)).toBe("ACTIVE");
    expect(rateState({ validFrom: "2026-01-01", validTo: "2026-12-31" }, today)).toBe("ACTIVE");
  });
  it("is ended once the end date has passed", () => {
    expect(rateState({ validFrom: "2025-01-01", validTo: "2026-06-14" }, today)).toBe("ENDED");
  });
  it("is upcoming before the start date", () => {
    expect(rateState({ validFrom: "2026-06-16" }, today)).toBe("UPCOMING");
  });
  it("has a word for every state", () => {
    expect(stateBadge("ACTIVE").label).toBe("Active");
    expect(stateBadge("ENDED").label).toBe("Ended");
    expect(stateBadge("UPCOMING").label).toBe("Starts later");
  });
});

describe("dates and numbers as text", () => {
  it("formats today in the local calendar", () => {
    expect(todayIso(new Date(2026, 0, 5))).toBe("2026-01-05");
    expect(todayIso(new Date(2026, 11, 31))).toBe("2026-12-31");
  });
  it("shows a period, open ended in words", () => {
    expect(periodText({ validFrom: "2026-04-01", validTo: "2027-03-31" })).toBe("01 Apr 2026 – 31 Mar 2027");
    expect(periodText({ validFrom: "2026-04-01" })).toBe("01 Apr 2026 – until further notice");
  });
  it("keeps API percentages as strings", () => {
    expect(percentText("2.25")).toBe("2.25%");
    expect(percentText(undefined)).toBe("—");
  });
  it("names a rate for the pickers", () => {
    expect(rateLabel({ rate: "2.25", cess: "1.10", validFrom: "2026-01-01" })).toBe("2.25% + 1.10% cess, from 01 Jan 2026");
    expect(rateLabel({ rate: "2.25", validFrom: "2026-01-01" })).toBe("2.25% + 0.00% cess, from 01 Jan 2026");
  });
  it("counts the HSN codes that use a rate", () => {
    expect(inUseText(0)).toBe("Not used yet");
    expect(inUseText(undefined)).toBe("Not used yet");
    expect(inUseText(1)).toBe("In use by 1 HSN code");
    expect(inUseText(4)).toBe("In use by 4 HSN codes");
  });
});

describe("filters", () => {
  it("maps the status filter to the API flag", () => {
    expect(activeParam("ACTIVE")).toBe(true);
    expect(activeParam("NOT_ACTIVE")).toBe(false);
    expect(activeParam("ALL")).toBeUndefined();
  });
  it("searches HSN only with 2 to 8 digits", () => {
    expect(hsnSearchTerm("1")).toBeUndefined();
    expect(hsnSearchTerm("12")).toBe("12");
    expect(hsnSearchTerm(" 123456 ")).toBe("123456");
    expect(hsnSearchTerm("123456789")).toBeUndefined();
    expect(hsnSearchTerm("12ab")).toBeUndefined();
  });
});

describe("registrations", () => {
  it("shows the state with its code", () => {
    expect(stateText({ stateName: "Sample State", stateCode: "99" })).toBe("Sample State (99)");
    expect(stateText({ stateCode: "99" })).toBe("(99)");
  });
  it("shows the trade name only when it differs", () => {
    expect(registrationName({ legalName: "Alpha Co", tradeName: "Alpha Pharmacy" })).toEqual({ legal: "Alpha Co", trade: "Alpha Pharmacy" });
    expect(registrationName({ legalName: "Alpha Co", tradeName: "alpha co" })).toEqual({ legal: "Alpha Co" });
    expect(registrationName({ legalName: "Alpha Co" })).toEqual({ legal: "Alpha Co" });
  });
});

describe("forms to requests", () => {
  it("sends a tax rate with a missing cess as 0 and leaves an empty end date out", () => {
    const v = taxRateForm.parse({ rate: "2.25", cess: "", validFrom: "2026-01-01", validTo: "" });
    expect(formToNewTaxRateRequest(v)).toEqual({ rate: "2.25", cess: "0", validFrom: "2026-01-01" });
    const w = taxRateForm.parse({ rate: "2.25", cess: "1.10", validFrom: "2026-01-01", validTo: "2026-12-31" });
    expect(formToNewTaxRateRequest(w)).toEqual({ rate: "2.25", cess: "1.10", validFrom: "2026-01-01", validTo: "2026-12-31" });
  });
  it("refuses a bad percentage and an end before the start", () => {
    expect(taxRateForm.safeParse({ rate: "101", cess: "", validFrom: "2026-01-01" }).success).toBe(false);
    expect(taxRateForm.safeParse({ rate: "2.255", cess: "", validFrom: "2026-01-01" }).success).toBe(false);
    expect(taxRateForm.safeParse({ rate: "2.25", cess: "", validFrom: "2026-02-01", validTo: "2026-01-01" }).success).toBe(false);
  });
  it("maps an HSN rate and checks the digits", () => {
    const v = hsnRateForm.parse({ hsn: " 123456 ", taxRateId: "r1", validFrom: "2026-01-01", validTo: "" });
    expect(formToNewHsnRateRequest(v)).toEqual({ hsn: "123456", taxRateId: "r1", validFrom: "2026-01-01" });
    expect(hsnRateForm.safeParse({ hsn: "12345", taxRateId: "r1", validFrom: "2026-01-01" }).success).toBe(false);
    expect(hsnRateForm.safeParse({ hsn: "1234", taxRateId: "", validFrom: "2026-01-01" }).success).toBe(false);
  });
  it("maps the end date and checks it against the row's start", () => {
    expect(formToEndDateRequest(endDateForm.parse({ validTo: "2026-12-31" }))).toEqual({ validTo: "2026-12-31" });
    expect(endBeforeStart("2026-06-01", "2026-05-31")).toBe(true);
    expect(endBeforeStart("2026-06-01", "2026-06-01")).toBe(false);
    expect(endBeforeStart(undefined, "2026-06-01")).toBe(false);
  });
});

describe("problemField", () => {
  const fields = ["rate", "validTo"] as const;
  it("returns the field the API names, when the form has it", () => {
    expect(problemField(new ApiError(400, { code: "TAX_PERCENT_INVALID", field: "rate" }), fields)).toBe("rate");
    expect(problemField(new ApiError(409, { code: "TAX_RATE_PERIOD_MISMATCH", field: "validTo" }), fields)).toBe("validTo");
  });
  it("returns null for other fields, no field and other errors", () => {
    expect(problemField(new ApiError(400, { code: "X", field: "hsn" }), fields)).toBeNull();
    expect(problemField(new ApiError(409, { code: "TAX_RATE_OVERLAP" }), fields)).toBeNull();
    expect(problemField(new Error("x"), fields)).toBeNull();
  });
});
