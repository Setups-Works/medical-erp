import { describe, expect, it } from "vitest";
import { ApiError } from "@marunthagam/api-client";
import { actionLabel, customerLabel, estimatedLineRefund, estimatedRefundTotal, isDateRangeError, linesText, plainNumber, restockChoiceLabel, restockLabel, restockMark, salesReturnErrorMessage, salesReturnHref } from "@/features/returns/salesReturnUtils";
import { returnStatus } from "@/features/returns/utils";

describe("returnStatus on a sales return", () => {
  it("says the three statuses in words", () => {
    expect(returnStatus("DRAFT").label).toBe("Draft");
    expect(returnStatus("POSTED")).toEqual({ label: "Posted", tint: "green" });
    expect(returnStatus("CANCELLED")).toEqual({ label: "Cancelled", tint: "red" });
  });
});

describe("customerLabel and linesText", () => {
  it("names a walk-in with no name", () => {
    expect(customerLabel(null)).toBe("Walk-in customer");
    expect(customerLabel("  ")).toBe("Walk-in customer");
    expect(customerLabel(" Ravi Stores ")).toBe("Ravi Stores");
  });
  it("counts lines", () => {
    expect(linesText(0)).toBe("0 lines");
    expect(linesText(1)).toBe("1 line");
    expect(linesText(3)).toBe("3 lines");
    expect(linesText(undefined)).toBe("0 lines");
  });
});

describe("restockLabel", () => {
  it("says what happens to a line's stock, in words", () => {
    expect(restockLabel("SALEABLE")).toBe("Saleable, goes back to stock");
    expect(restockLabel("NOT_SALEABLE")).toBe("Not saleable, not restocked");
    expect(restockLabel("PENDING")).toBe("Not decided yet");
    expect(restockLabel("QUARANTINE")).toBe("Quarantine");
    expect(restockLabel(undefined)).toBe("Unknown");
  });
});

describe("actionLabel", () => {
  it("labels the two actions and falls back for a new one", () => {
    expect(actionLabel("NEW_RETURN")).toBe("New sales return");
    expect(actionLabel("EXCHANGE")).toBe("Exchange");
    expect(actionLabel("PRINT_SLIP")).toBe("Print slip");
    expect(actionLabel(undefined)).toBe("Action");
  });
});

describe("plainNumber", () => {
  it("drops trailing zeros without rounding", () => {
    expect(plainNumber("2.0000")).toBe("2");
    expect(plainNumber("1.5000")).toBe("1.5");
    expect(plainNumber("12.0000")).toBe("12");
    expect(plainNumber(undefined)).toBe("");
  });
});

describe("errors", () => {
  const err = (status: number, code: string, detail: string) => new ApiError(status, { code, detail });
  it("shows the server's own words for RETURNS_SALES_ codes", () => {
    expect(salesReturnErrorMessage(err(400, "RETURNS_SALES_REASON_INVALID", "Choose a reason from the list."), "x")).toBe("Choose a reason from the list.");
  });
  it("uses the shared wording for server errors", () => {
    expect(salesReturnErrorMessage(err(500, "HTTP_500", "boom"), "x")).toBe("Something went wrong on our side. Try again in a moment.");
    expect(salesReturnErrorMessage(new Error("nope"), "Couldn't load.")).toBe("Couldn't load.");
  });
  it("tells a bad period from a failed load", () => {
    expect(isDateRangeError(err(400, "RETURNS_SALES_DATE_RANGE_INVALID", "x"))).toBe(true);
    expect(isDateRangeError(err(500, "HTTP_500", "x"))).toBe(false);
    expect(isDateRangeError(null)).toBe(false);
  });
});

describe("restockMark", () => {
  it("says in words whether a line goes back to stock", () => {
    expect(restockMark("SALEABLE")).toBe("Goes back to stock");
    expect(restockMark("NOT_SALEABLE")).toBe("Not saleable, stays out");
    expect(restockMark("PENDING")).toBe("Decide at posting");
    expect(restockMark("QUARANTINE")).toBe("Quarantine");
    expect(restockMark(undefined)).toBe("Unknown");
  });
});

describe("salesReturnHref", () => {
  it("points at the static details route with the id encoded", () => {
    expect(salesReturnHref("abc")).toBe("/sales/returns/detail/?id=abc");
    expect(salesReturnHref("a b")).toBe("/sales/returns/detail/?id=a%20b");
  });
});

describe("new sales return helpers", () => {
  it("names the restock choices", () => {
    expect(restockChoiceLabel("SALEABLE")).toBe("Goes back to stock");
    expect(restockChoiceLabel("NOT_SALEABLE")).toBe("Not saleable");
    expect(restockChoiceLabel("PENDING")).toBe("Decide at posting");
  });
  it("estimates a line as quantity x rate plus GST, in exact decimals", () => {
    expect(estimatedLineRefund("2", "10.0000", "12.0000")).toBe("22.4000");
    expect(estimatedLineRefund("0.1", "0.2", "0")).toBe("0.0200");
    expect(estimatedLineRefund("3", "33.3333", "5.0000")).toBe("104.9999");
  });
  it("gives no estimate for a blank, zero or malformed quantity", () => {
    for (const qty of ["", "0", "0.0000", "abc", "1.00001"]) expect(estimatedLineRefund(qty, "10", "12")).toBe("");
  });
  it("adds the lines without drift", () => {
    expect(estimatedRefundTotal(["0.1000", "0.2000", ""])).toBe("0.3000");
    expect(estimatedRefundTotal([])).toBe("0.0000");
  });
  it("shows the idempotency clash in plain words", () => {
    expect(salesReturnErrorMessage(new ApiError(409, { code: "COMMON_IDEMPOTENCY_MISMATCH", detail: "x" }), "f")).toContain("different details");
  });
});
