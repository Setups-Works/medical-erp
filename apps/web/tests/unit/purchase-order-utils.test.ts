import { describe, expect, it } from "vitest";
import { ApiError } from "@marunthagam/api-client";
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

describe("purchase order page helpers", () => {
  it("builds the order page link with the id in the query", async () => {
    const { orderHref } = await import("@/features/purchase/utils");
    expect(orderHref("abc-1")).toBe("/purchase/orders/detail/?id=abc-1");
  });

  it("orders the timeline and leaves out steps with no time", async () => {
    const { orderTimeline, formatStamp } = await import("@/features/purchase/utils");
    expect(orderTimeline({ createdAt: "2026-12-01T10:00:00Z" }).map((s) => s.key)).toEqual(["created"]);
    expect(orderTimeline({ createdAt: "a", issuedAt: "b", cancelledAt: "c" }).map((s) => s.key)).toEqual(["created", "issued", "cancelled"]);
    expect(orderTimeline({ createdAt: "a", cancelledAt: "c" }).map((s) => s.key)).toEqual(["created", "cancelled"]);
    expect(orderTimeline({})).toEqual([]);
    expect(formatStamp(undefined)).toBe("");
    expect(formatStamp("not a date")).toBe("");
    expect(formatStamp("2026-12-04T09:05:00Z")).toMatch(/^04 Dec 2026, \d\d:\d\d$/);
  });

  it("says how much of an order has arrived", async () => {
    const { orderReceiving } = await import("@/features/purchase/utils");
    const label = (status: string, ...lines: [string, string][]) => orderReceiving({ status, lines: lines.map(([qty, receivedQty]) => ({ qty, receivedQty })) }).label;
    expect(label("DRAFT", ["10.000", "0.000"])).toBe("Not issued yet");
    expect(label("ISSUED", ["10.000", "0.000"])).toBe("Nothing received yet");
    expect(label("ISSUED", ["10.000", "10.000"], ["5.000", "2.000"])).toBe("Partly received");
    expect(label("ISSUED", ["10.000", "10.000"], ["5.000", "5.500"])).toBe("Fully received");
    expect(label("CANCELLED", ["10.000", "4.000"])).toBe("Cancelled");
  });
});
