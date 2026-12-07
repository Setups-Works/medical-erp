import { describe, expect, it } from "vitest";
import { actionLabel, customerLabel, isDateRangeError, linesText, salesInvoiceErrorMessage, salesInvoiceStatus } from "@/features/sales/utils";
import { ApiError } from "@meno/api-client";

describe("salesInvoiceStatus", () => {
  it("says the status in words with a tint", () => {
    expect(salesInvoiceStatus("POSTED")).toEqual({ label: "Posted", tint: "green" });
    expect(salesInvoiceStatus("CANCELLED")).toEqual({ label: "Cancelled", tint: "red" });
  });
  it("shows an unknown status as sent, in sentence case", () => {
    expect(salesInvoiceStatus("ON_HOLD")).toEqual({ label: "On_hold", tint: "slate" });
    expect(salesInvoiceStatus(undefined)).toEqual({ label: "Unknown", tint: "slate" });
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

describe("actionLabel", () => {
  it("labels the three actions and falls back for a new one", () => {
    expect(actionLabel("REPRINT")).toBe("Reprint");
    expect(actionLabel("SHARE")).toBe("Share");
    expect(actionLabel("CANCEL")).toBe("Cancel invoice");
    expect(actionLabel("EMAIL_COPY")).toBe("Email copy");
    expect(actionLabel(undefined)).toBe("Action");
  });
});

describe("errors", () => {
  const err = (status: number, code: string, detail: string) => new ApiError(status, { code, detail });
  it("shows the server's own words for SALES_ codes", () => {
    expect(salesInvoiceErrorMessage(err(400, "SALES_DATE_RANGE_INVALID", "Pick a period of at most 366 days."), "x")).toBe("Pick a period of at most 366 days.");
  });
  it("uses the shared wording for server errors", () => {
    expect(salesInvoiceErrorMessage(err(500, "HTTP_500", "boom"), "x")).toBe("Something went wrong on our side. Try again in a moment.");
    expect(salesInvoiceErrorMessage(new Error("nope"), "Couldn't load.")).toBe("Couldn't load.");
  });
  it("tells a bad period from a failed load", () => {
    expect(isDateRangeError(err(400, "SALES_DATE_RANGE_INVALID", "x"))).toBe(true);
    expect(isDateRangeError(err(500, "HTTP_500", "x"))).toBe(false);
    expect(isDateRangeError(null)).toBe(false);
  });
});
