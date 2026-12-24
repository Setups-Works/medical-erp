import { describe, expect, it } from "vitest";
import { ApiError } from "@marunthagam/api-client";
import { canCancelGrn, grnErrorMessage, grnStatus, isExpiredOn, isGrnNumberSeriesMissing, isGrnStale, qtyOrUndefined, showQty, sumQty } from "@/features/purchase/grnUtils";

const problem = (code: string, status = 400, detail = "Raw server text.") => new ApiError(status, { type: "x", title: "Error", status, detail, code });

describe("goods received note helpers", () => {
  it("labels statuses and only a draft can be cancelled", () => {
    expect(grnStatus("DRAFT").label).toBe("Draft");
    expect(grnStatus("CANCELLED").label).toBe("Cancelled");
    expect(grnStatus("POSTED").label).toBe("Posted");
    expect(canCancelGrn("DRAFT")).toBe(true);
    expect(canCancelGrn("CANCELLED")).toBe(false);
  });

  it("sums quantities exactly at 3 decimals, counting blanks and non-numbers as 0", () => {
    expect(sumQty(["0.1", "0.2", "", undefined, "abc"])).toBe("0.300");
    expect(sumQty(["99999.999", "0.001"])).toBe("100000.000");
    expect(sumQty([])).toBe("0.000");
  });

  it("prints quantities without trailing zeros", () => {
    expect(showQty("10.000")).toBe("10");
    expect(showQty("2.500")).toBe("2.5");
    expect(showQty(undefined)).toBe("0");
  });

  it("leaves a blank quantity out of the request", () => {
    expect(qtyOrUndefined("  ")).toBeUndefined();
    expect(qtyOrUndefined(" 2.5 ")).toBe("2.5");
  });

  it("flags a batch as expired only when its expiry is before the day of receipt", () => {
    expect(isExpiredOn("2026-12-03", "2026-12-04")).toBe(true);
    expect(isExpiredOn("2026-12-04", "2026-12-04")).toBe(false);
    expect(isExpiredOn("", "2026-12-04")).toBe(false);
  });

  it("maps known codes to friendly lines and never shows raw text for unknown ones", () => {
    expect(grnErrorMessage(problem("TENANCY_NUMBER_SERIES_MISSING", 409), "x")).toContain("Goods received note series");
    expect(grnErrorMessage(problem("COMMON_VERSION_CONFLICT", 409), "x")).toContain("Someone else changed");
    expect(grnErrorMessage(problem("SOMETHING_NEW"), "Couldn't save.")).toBe("Couldn't save.");
    expect(grnErrorMessage(new Error("boom"), "Couldn't save.")).toBe("Couldn't save.");
    expect(isGrnStale(problem("COMMON_VERSION_CONFLICT", 409))).toBe(true);
    expect(isGrnNumberSeriesMissing(problem("TENANCY_NUMBER_SERIES_MISSING", 409))).toBe(true);
  });
});
