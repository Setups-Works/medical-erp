import { describe, expect, it } from "vitest";
import { ApiError } from "@marunthagam/api-client";
import { expiryHint, inspectionChanged, inspectionCustomer, inspectionErrorMessage, isInspectionSearchError, isInspectionStale, plainQty, resultBadge, INSPECTION_STALE } from "@/features/returns/returnInspectionUtils";

const apiError = (status: number, code: string, detail = "") => new ApiError(status, { code, detail });

describe("resultBadge", () => {
  it("says the result in words with a tint, and not inspected when there is none", () => {
    expect(resultBadge("SALEABLE", "Saleable")).toEqual({ label: "Saleable", tint: "green" });
    expect(resultBadge("DAMAGED", "Damaged")).toEqual({ label: "Damaged", tint: "amber" });
    expect(resultBadge("EXPIRED")).toEqual({ label: "Expired", tint: "red" });
    expect(resultBadge(null).label).toBe("Not inspected");
  });
});

describe("expiryHint", () => {
  it("shows the batch expiry beside the choice and says when it has passed", () => {
    expect(expiryHint(null, "2026-12-08")).toBeNull();
    expect(expiryHint("2027-03-31", "2026-12-08")).toMatchObject({ passed: false });
    expect(expiryHint("2027-03-31", "2026-12-08")?.text).toMatch(/^Expires /);
    expect(expiryHint("2026-11-30", "2026-12-08")).toMatchObject({ passed: true });
    expect(expiryHint("2026-12-08", "2026-12-08")?.passed).toBe(false);
  });
});

describe("inspectionChanged", () => {
  it("needs a choice, and a different choice or note than what is saved", () => {
    expect(inspectionChanged({ result: "", note: "" }, { result: "", note: "" })).toBe(false);
    expect(inspectionChanged({ result: "", note: "" }, { result: "DAMAGED", note: "" })).toBe(true);
    expect(inspectionChanged({ result: "DAMAGED", note: "a" }, { result: "DAMAGED", note: " a " })).toBe(false);
    expect(inspectionChanged({ result: "DAMAGED", note: "a" }, { result: "DAMAGED", note: "b" })).toBe(true);
    expect(inspectionChanged({ result: "DAMAGED", note: "a" }, { result: "SALEABLE", note: "a" })).toBe(true);
  });
});

describe("messages", () => {
  it("a version clash says to reload, a closed return and the API's own words are shown as sent", () => {
    expect(inspectionErrorMessage(apiError(409, "COMMON_VERSION_CONFLICT", "Someone else changed this just now."), "x")).toBe(INSPECTION_STALE);
    expect(inspectionErrorMessage(apiError(409, "RETURNS_INSPECTION_NOT_DRAFT", "This return is already closed."), "x")).toBe("This return is already closed.");
    expect(inspectionErrorMessage(new Error("boom"), "Couldn't save.")).toBe("Couldn't save.");
    expect(isInspectionStale(apiError(409, "COMMON_VERSION_CONFLICT"))).toBe(true);
    expect(isInspectionStale(apiError(409, "RETURNS_INSPECTION_NOT_DRAFT"))).toBe(true);
    expect(isInspectionStale(apiError(400, "RETURNS_INSPECTION_RESULT_INVALID"))).toBe(false);
    expect(isInspectionSearchError(apiError(400, "RETURNS_INSPECTION_SEARCH_TOO_SHORT"))).toBe(true);
  });
});

describe("small helpers", () => {
  it("reads quantities without trailing zeros and names a walk-in", () => {
    expect(plainQty("2.0000")).toBe("2");
    expect(plainQty("1.5000")).toBe("1.5");
    expect(plainQty("10.0000")).toBe("10");
    expect(plainQty(undefined)).toBe("");
    expect(inspectionCustomer(null)).toBe("Walk-in customer");
    expect(inspectionCustomer(" Asha ")).toBe("Asha");
  });
});
