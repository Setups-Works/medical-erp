import { describe, expect, it } from "vitest";
import { ApiError } from "@marunthagam/api-client";
import { cancelCollectionSheetFormFor, collectionEntryFormFor, newCollectionSheetFormFor } from "@marunthagam/validation";
import { collectionError, isSeriesMissing, isStale, sheetStatus } from "@/features/collections/utils";

const problem = (code: string, status = 409, detail = "text for people") => new ApiError(status, { code, detail });
const entry = (over: Record<string, string> = {}) => ({ amount: "100", collectedOn: "2026-12-20", reference: "", note: "", ...over });

describe("collection sheet utils", () => {
  it("names statuses and recognises stale and numbering errors", () => {
    expect(sheetStatus("OPEN").label).toBe("Open");
    expect(sheetStatus("CLOSED").tint).toBe("green");
    expect(sheetStatus("ODD").label).toBe("Odd");
    expect(isStale(problem("COMMON_VERSION_CONFLICT"))).toBe(true);
    expect(isStale(problem("PAYMENT_COLLECTION_NOT_OPEN"))).toBe(true);
    expect(isStale(problem("PAYMENT_COLLECTION_BILL_TAKEN", 422))).toBe(false);
    expect(isSeriesMissing(problem("TENANCY_NUMBER_SERIES_MISSING"))).toBe(true);
  });

  it("shows the server's sentence, and a plain one when If-Match was missing", () => {
    expect(collectionError(problem("PAYMENT_COLLECTION_BILL_TAKEN", 422, "INV-1 is already on sheet COL-1."), "x")).toBe("INV-1 is already on sheet COL-1.");
    expect(collectionError(problem("COMMON_PRECONDITION_REQUIRED", 428), "x")).toBe("Reload the sheet and try again.");
  });
});

describe("collection sheet forms", () => {
  it("needs a collector and keeps notes short", () => {
    const f = newCollectionSheetFormFor({ notesMaxLength: 10 });
    expect(f.safeParse({ salesmanId: "", branchId: "", notes: "" }).success).toBe(false);
    expect(f.safeParse({ salesmanId: "s1", branchId: "", notes: "x".repeat(11) }).success).toBe(false);
    expect(f.safeParse({ salesmanId: "s1", branchId: "", notes: "Round 1" }).success).toBe(true);
  });

  it("accepts an amount up to what is left, on a date between the sheet date and today", () => {
    const f = collectionEntryFormFor({ remaining: "300.00", sheetDate: "2026-12-18", today: "2026-12-22" });
    expect(f.safeParse(entry()).success).toBe(true);
    expect(f.safeParse(entry({ amount: "300.00" })).success).toBe(true);
    expect(f.safeParse(entry({ amount: "300.01" })).success).toBe(false);
    expect(f.safeParse(entry({ amount: "0" })).success).toBe(false);
    expect(f.safeParse(entry({ amount: "1.23456" })).success).toBe(false);
    expect(f.safeParse(entry({ amount: "abc" })).success).toBe(false);
    expect(f.safeParse(entry({ collectedOn: "2026-12-17" })).success).toBe(false);
    expect(f.safeParse(entry({ collectedOn: "2026-12-23" })).success).toBe(false);
    expect(f.safeParse(entry({ reference: "x".repeat(41) })).success).toBe(false);
  });

  it("compares amounts without floating point", () => {
    const f = collectionEntryFormFor({ remaining: "0.3000" });
    expect(f.safeParse(entry({ amount: "0.3" })).success).toBe(true);
    expect(f.safeParse(entry({ amount: "0.3001" })).success).toBe(false);
  });

  it("needs a reason to cancel", () => {
    const f = cancelCollectionSheetFormFor(10);
    expect(f.safeParse({ reason: "  " }).success).toBe(false);
    expect(f.safeParse({ reason: "x".repeat(11) }).success).toBe(false);
    expect(f.safeParse({ reason: "Wrong round" }).success).toBe(false);
    expect(f.safeParse({ reason: "Wrong" }).success).toBe(true);
  });
});
