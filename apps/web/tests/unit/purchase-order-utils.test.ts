import { describe, expect, it } from "vitest";
import { ApiError } from "@meno/api-client";
import { canCancel, canIssue, isNumberSeriesMissing, lineAmount, orderErrorMessage, orderStatus, orderSubtotal, trimDecimal } from "@/features/purchase/utils";

const problem = (code: string, detail = "raw server text", status = 409) => new ApiError(status, { code, detail });

describe("purchase order utils", () => {
  it("works a line amount at 4 decimals without float drift", () => {
    expect(lineAmount("10", "12.5")).toBe("125.0000");
    expect(lineAmount("0.1", "0.2")).toBe("0.0200");
    expect(lineAmount("3", "33.3333")).toBe("99.9999");
    expect(lineAmount("0.001", "0.0001")).toBe("0.0000");
    expect(lineAmount("", "1")).toBe("");
    expect(lineAmount("1", "abc")).toBe("");
  });

  it("sums the line amounts, skipping lines not filled in yet", () => {
    expect(orderSubtotal([{ qty: "10", rate: "12.5" }, { qty: "2.5", rate: "98.5" }, { qty: "", rate: "" }])).toBe("371.2500");
    expect(orderSubtotal([])).toBe("0.0000");
  });

  it("trims trailing zeros of an API decimal for editing", () => {
    expect(trimDecimal("98.5000")).toBe("98.5");
    expect(trimDecimal("10.000")).toBe("10");
    expect(trimDecimal("100")).toBe("100");
  });

  it("names the statuses and what can be done with them", () => {
    expect(orderStatus("DRAFT").label).toBe("Draft");
    expect(orderStatus("ISSUED").label).toBe("Issued");
    expect(orderStatus("CANCELLED").label).toBe("Cancelled");
    expect(orderStatus("PARTLY").label).toBe("Partly");
    expect(canIssue("DRAFT")).toBe(true);
    expect(canIssue("ISSUED")).toBe(false);
    expect(canCancel("ISSUED")).toBe(true);
    expect(canCancel("CANCELLED")).toBe(false);
  });

  it("maps known codes to friendly words and never shows server text for unknown ones", () => {
    expect(orderErrorMessage(problem("TENANCY_NUMBER_SERIES_MISSING"), "x")).toMatch(/Numbering for purchase orders isn't set up/);
    expect(orderErrorMessage(problem("COMMON_VERSION_CONFLICT"), "x")).toMatch(/Someone else changed/);
    expect(orderErrorMessage(problem("SOMETHING_NEW"), "Couldn't save.")).toBe("Couldn't save.");
    expect(orderErrorMessage(problem("CATALOG_ITEM_DISCONTINUED", "Sample is discontinued, so it can't be ordered.", 422), "x")).toBe("Sample is discontinued, so it can't be ordered.");
    expect(isNumberSeriesMissing(problem("TENANCY_NUMBER_SERIES_MISSING"))).toBe(true);
  });
});
