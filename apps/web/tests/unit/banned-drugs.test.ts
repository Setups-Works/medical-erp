import { describe, expect, it } from "vitest";
import type { BannedDrug } from "@marunthagam/api-client";
import type { BannedDrugValues } from "@marunthagam/validation";
import { bannedSearchTerm, formToBannedRequest, isLifted, tabCounts, targetText, todayIso } from "@/features/compliance/bannedDrugs";

const entry = (over: Partial<BannedDrug>): BannedDrug => ({ id: "1", kind: "BANNED", title: "Test", referenceNo: "N-1", notifiedOn: "2026-01-01", status: "ACTIVE", version: 0, ...over });
const values = (over: Partial<BannedDrugValues>): BannedDrugValues => ({ kind: "BANNED", title: "Test", itemId: "", batchNo: "", referenceNo: "N-1", notifiedOn: "2026-01-01", sourceNote: "", reason: "", ...over });

describe("banned drugs helpers (CAT-12)", () => {
  it("searches from 2 characters", () => {
    expect(bannedSearchTerm("a")).toBeUndefined();
    expect(bannedSearchTerm(" ab ")).toBe("ab");
  });

  it("counts the tabs from the summary", () => {
    expect(tabCounts(undefined)).toEqual({ ACTIVE: 0, LIFTED: 0, ALL: 0 });
    expect(tabCounts({ activeBanned: 2, activeRecalled: 1, lifted: 4 })).toEqual({ ACTIVE: 3, LIFTED: 4, ALL: 7 });
  });

  it("leaves empty text out and sends a batch for a recall only", () => {
    expect(formToBannedRequest(values({}))).toMatchObject({ kind: "BANNED", itemId: undefined, batchNo: undefined, sourceNote: undefined, reason: undefined });
    expect(formToBannedRequest(values({ kind: "RECALLED", batchNo: "B1", itemId: "abc" }))).toMatchObject({ batchNo: "B1", itemId: "abc" });
    expect(formToBannedRequest(values({ kind: "BANNED", batchNo: "B1" })).batchNo).toBeUndefined();
  });

  it("says what an entry points at", () => {
    expect(targetText(entry({}))).toBe("Not linked to a medicine");
    expect(targetText(entry({ itemName: "Test Syrup" }))).toBe("Test Syrup");
    expect(targetText(entry({ kind: "RECALLED", itemName: "Test Syrup" }))).toBe("Test Syrup · Every batch");
    expect(targetText(entry({ kind: "RECALLED", itemName: "Test Syrup", batchNo: "B1" }))).toBe("Test Syrup · Batch B1");
  });

  it("knows a lifted entry and formats today", () => {
    expect(isLifted(entry({ status: "LIFTED" }))).toBe(true);
    expect(isLifted(entry({}))).toBe(false);
    expect(todayIso(new Date(2026, 11, 9))).toBe("2026-12-09");
  });
});
