import { describe, expect, it } from "vitest";
import {
  batchesText,
  driftHeadline,
  driftWords,
  hasDrift,
  levelToForm,
  lowStateBadge,
  missingCostText,
  optionalQtyText,
  plainQty,
  qtyOrUndefined,
  runStatus,
  runTrigger,
  suggestedText,
  tileLowStockHref,
  tileText,
  tileUnit,
} from "@/features/inventory/utils";

describe("low stock helpers", () => {
  it("names a state in words and colour", () => {
    expect(lowStateBadge("OUT")).toEqual({ label: "Out of stock", tint: "red" });
    expect(lowStateBadge("LOW")).toEqual({ label: "Low", tint: "amber" });
    expect(lowStateBadge("OK")).toEqual({ label: "Enough", tint: "green" });
    expect(lowStateBadge("NEW_STATE").label).toBe("New state");
  });
  it("says so when there is no suggestion or no maximum", () => {
    expect(suggestedText("325.0000")).toBe("325");
    expect(suggestedText(undefined)).toBe("No suggestion");
    expect(suggestedText("")).toBe("No suggestion");
    expect(optionalQtyText("12.5000")).toBe("12.5");
    expect(optionalQtyText(undefined)).toBe("Not set");
  });
  it("edits a quantity as plain text (no grouping, no trailing zeros), by string work", () => {
    expect(plainQty("1200.5000")).toBe("1200.5");
    expect(plainQty("10.0000")).toBe("10");
    expect(plainQty("0.0001")).toBe("0.0001");
    expect(plainQty(undefined)).toBe("");
    expect(levelToForm({ itemId: "i", branchId: "b", minQty: "5.0000", maxQty: undefined, reorderQty: "2.5000" })).toEqual({ itemId: "i", branchId: "b", minQty: "5", maxQty: "", reorderQty: "2.5" });
  });
  it("sends a blank box as nothing", () => {
    expect(qtyOrUndefined("  ")).toBeUndefined();
    expect(qtyOrUndefined(" 4 ")).toBe("4");
  });
  it("the dashboard's Low stock tile is a count of medicines that links to the page", () => {
    expect(tileText("LOW_STOCK", "1234")).toBe("1,234");
    expect(tileUnit("LOW_STOCK", "1")).toBe("medicine at or below its reorder level");
    expect(tileUnit("LOW_STOCK", "4")).toBe("medicines at or below their reorder level");
    expect(tileLowStockHref("LOW_STOCK")).toBe("/inventory/low-stock/");
    expect(tileLowStockHref("EXPIRED")).toBeUndefined();
  });
});

describe("valuation helpers", () => {
  it("warns about batches with no cost in words", () => {
    expect(missingCostText(0)).toBe("");
    expect(missingCostText(undefined)).toBe("");
    expect(missingCostText(1)).toBe("1 batch has no cost recorded and counts as 0.");
    expect(missingCostText(3)).toBe("3 batches have no cost recorded and count as 0.");
  });
  it("counts batches", () => {
    expect(batchesText(1)).toBe("1 batch");
    expect(batchesText(1200)).toBe("1,200 batches");
    expect(batchesText(undefined)).toBe("0 batches");
  });
});

describe("reconciliation helpers", () => {
  it("words the signed difference (balance minus ledger)", () => {
    expect(driftWords("2.0000")).toBe("System shows more than the ledger");
    expect(driftWords("-3.0000")).toBe("System shows less than the ledger");
    expect(driftWords("0.0000")).toBe("Matches the ledger");
    expect(driftWords(undefined)).toBe("Matches the ledger");
    expect(hasDrift("-0.0001")).toBe(true);
    expect(hasDrift("0.0000")).toBe(false);
  });
  it("headlines the drift count", () => {
    expect(driftHeadline(0)).toBe("No drift: every batch balance matches its ledger.");
    expect(driftHeadline(1)).toBe("1 batch differs from its ledger.");
    expect(driftHeadline(1500)).toBe("1,500 batches differ from their ledger.");
  });
  it("names a run's status and who ran it", () => {
    expect(runStatus("CLEAN")).toEqual({ label: "No drift", tint: "green" });
    expect(runStatus("DRIFT")).toEqual({ label: "Drift found", tint: "red" });
    expect(runTrigger("SCHEDULED", undefined)).toBe("Nightly check");
    expect(runTrigger("MANUAL", "Asha")).toBe("Run by Asha");
    expect(runTrigger("MANUAL", undefined)).toBe("Run by a person");
  });
});
