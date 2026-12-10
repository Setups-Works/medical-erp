import { describe, expect, it } from "vitest";
import {
  BATCH_STATUS_FILTER_OPTIONS,
  batchCost,
  batchStatusBadge,
  parseBatchStatus,
  batchStatusLabel,
  batchValueText,
  claimCoverage,
  daysPastExpiryText,
  daysToExpiryText,
  expiryBadge,
  formatQty,
  isSearchTooShort,
  isStockOut,
  movementLabel,
  parseStockView,
  rowExpiryBadge,
  signedQty,
  sourceLabel,
  sortTiles,
  tileStockHref,
  tileText,
  tileTitle,
  tileUnit,
  tileView,
} from "@/features/inventory/utils";

describe("inventory dashboard helpers", () => {
  it("titles the six known tiles", () => {
    expect(["STOCK_VALUE", "LOW_STOCK", "NEAR_EXPIRY", "EXPIRED", "DEAD_STOCK", "PENDING_GRNS"].map(tileTitle)).toEqual([
      "Stock value",
      "Low stock",
      "Near expiry",
      "Expired",
      "Dead stock",
      "Pending GRNs",
    ]);
  });

  it("titles an unknown key from its words, and copes with none", () => {
    expect(tileTitle("EXPIRING_SOON")).toBe("Expiring soon");
    expect(tileTitle(undefined)).toBe("Figure");
    expect(tileTitle("")).toBe("Figure");
  });

  it("orders known tiles first, unknown ones after", () => {
    const sorted = sortTiles([{ key: "ZED" }, { key: "PENDING_GRNS" }, { key: "STOCK_VALUE" }]);
    expect(sorted.map((t) => t.key)).toEqual(["STOCK_VALUE", "PENDING_GRNS", "ZED"]);
  });

  it("shows NOT_AVAILABLE and null as unavailable with the reason, never 0", () => {
    expect(tileView({ key: "LOW_STOCK", status: "NOT_AVAILABLE", reason: " Needs the ledger. " })).toEqual({ kind: "unavailable", reason: "Needs the ledger." });
    expect(tileView({ key: "LOW_STOCK", status: "NOT_AVAILABLE" })).toEqual({ kind: "unavailable", reason: undefined });
  });

  it("shows a value string exactly as sent, even for an unknown status", () => {
    expect(tileView({ key: "STOCK_VALUE", status: "AVAILABLE", value: "1234567.8900" })).toEqual({ kind: "value", value: "1234567.8900" });
    expect(tileView({ key: "EXPIRED", status: "SOMETHING_NEW", value: "0" })).toEqual({ kind: "value", value: "0" });
  });

  it("treats a blank value as unavailable", () => {
    expect(tileView({ key: "EXPIRED", status: "AVAILABLE", value: "  " }).kind).toBe("unavailable");
  });
});

describe("dashboard tile text", () => {
  it("shows stock value as rupees and expiry tiles as counts, never as raw strings", () => {
    expect(tileText("STOCK_VALUE", "1234567.8900")).toBe("₹12,34,567.89");
    expect(tileText("NEAR_EXPIRY", "1234")).toBe("1,234");
    expect(tileText("EXPIRED", "0")).toBe("0");
    expect(tileText("SOMETHING_NEW", "7.5")).toBe("7.5");
  });

  it("words the unit of a batch count", () => {
    expect(tileUnit("EXPIRED", "1")).toBe("batch");
    expect(tileUnit("NEAR_EXPIRY", "3")).toBe("batches");
    expect(tileUnit("STOCK_VALUE", "10.0000")).toBeUndefined();
  });

  it("links only the tiles that have a stock view", () => {
    expect(tileStockHref("STOCK_VALUE")).toBe("/inventory/stock/");
    expect(tileStockHref("NEAR_EXPIRY")).toBe("/inventory/stock/?view=NEAR_EXPIRY");
    expect(tileStockHref("EXPIRED")).toBe("/inventory/stock/?view=EXPIRED");
    expect(tileStockHref("LOW_STOCK")).toBeUndefined();
  });
});

describe("stock overview helpers", () => {
  it("trims a 4 dp quantity without touching the digits", () => {
    expect(formatQty("120.0000")).toBe("120");
    expect(formatQty("12.5000")).toBe("12.5");
    expect(formatQty("0.0000")).toBe("0");
    expect(formatQty("1234567.1250")).toBe("12,34,567.125");
    expect(formatQty("-3.0000")).toBe("−3");
    expect(formatQty("")).toBe("");
    expect(formatQty(undefined)).toBe("");
  });

  it("signs a movement quantity", () => {
    expect(signedQty("5.0000")).toBe("+5");
    expect(signedQty("-2.5000")).toBe("−2.5");
    expect(isStockOut("-2.5000")).toBe(true);
    expect(isStockOut("2.5000")).toBe(false);
  });

  it("reads a ?view= safely", () => {
    expect(parseStockView("NEAR_EXPIRY")).toBe("NEAR_EXPIRY");
    expect(parseStockView("EXPIRED")).toBe("EXPIRED");
    expect(parseStockView("nonsense")).toBe("ALL");
    expect(parseStockView(null)).toBe("ALL");
  });

  it("puts movement types, sources and statuses in words", () => {
    expect(movementLabel("PURCHASE")).toBe("Purchase received");
    expect(movementLabel("TRANSFER_OUT")).toBe("Transfer out");
    expect(movementLabel("NEW_KIND")).toBe("New kind");
    expect(movementLabel(undefined)).toBe("Movement");
    expect(sourceLabel("PURCHASE_INVOICE")).toBe("Purchase invoice");
    expect(sourceLabel(undefined)).toBe("");
    expect(batchStatusLabel("RECALLED")).toBe("Recalled");
  });

  it("names the expiry state in words, and nothing for a fine batch", () => {
    expect(expiryBadge("EXPIRED")).toEqual({ label: "Expired", tint: "red" });
    expect(expiryBadge("NEAR_EXPIRY")).toEqual({ label: "Near expiry", tint: "amber" });
    expect(expiryBadge("OK")).toBeNull();
    expect(rowExpiryBadge({ hasExpired: true, hasNearExpiry: true })?.label).toBe("Expired");
    expect(rowExpiryBadge({ hasExpired: false, hasNearExpiry: true })?.label).toBe("Near expiry");
    expect(rowExpiryBadge({})).toBeNull();
  });

  it("says days to expiry plainly", () => {
    expect(daysToExpiryText(12)).toBe("In 12 days");
    expect(daysToExpiryText(1)).toBe("In 1 day");
    expect(daysToExpiryText(0)).toBe("Expires today");
    expect(daysToExpiryText(-5)).toBe("Expired 5 days ago");
    expect(daysToExpiryText(undefined)).toBe("");
  });

  it("never shows a missing cost as 0", () => {
    expect(batchValueText("63.0000")).toBe("₹63.00");
    expect(batchValueText(undefined)).toBe("No cost recorded");
    expect(batchValueText(" ")).toBe("No cost recorded");
  });

  it("flags a search that is too short", () => {
    expect(isSearchTooShort("p")).toBe(true);
    expect(isSearchTooShort("pa")).toBe(false);
    expect(isSearchTooShort("  ")).toBe(false);
  });
});

describe("batch stock helpers", () => {
  it("offers any status first, then the closed list of batch statuses", () => {
    expect(BATCH_STATUS_FILTER_OPTIONS.map((o) => o.value)).toEqual(["ANY", "ACTIVE", "BLOCKED", "RECALLED"]);
  });

  it("parses a status filter, treating any or unknown as no filter", () => {
    expect(parseBatchStatus("BLOCKED")).toBe("BLOCKED");
    expect(parseBatchStatus("ANY")).toBeUndefined();
    expect(parseBatchStatus("LOST")).toBeUndefined();
    expect(parseBatchStatus(null)).toBeUndefined();
  });

  it("flags blocked and recalled batches, not active ones", () => {
    expect(batchStatusBadge("ACTIVE")).toBeNull();
    expect(batchStatusBadge(undefined)).toBeNull();
    expect(batchStatusBadge("BLOCKED")).toEqual({ label: "Blocked", tint: "amber" });
    expect(batchStatusBadge("RECALLED")).toEqual({ label: "Recalled", tint: "red" });
  });

  it("takes the landed cost, else the purchase rate, else says none", () => {
    expect(batchCost({ landedCost: "8.0000", purchaseRate: "9.0000" })).toEqual({ amount: "₹8.00", basis: "Landed cost" });
    expect(batchCost({ landedCost: null, purchaseRate: "5.5000" })).toEqual({ amount: "₹5.50", basis: "Purchase rate" });
    expect(batchCost({ landedCost: " ", purchaseRate: undefined })).toBeNull();
  });
});

describe("claimCoverage", () => {
  it("says fully claimed when nothing is left", () => {
    expect(claimCoverage({ damagedQty: "4.0000", claimedQty: "4.0000", unclaimedQty: "0.0000" })).toEqual({ label: "Fully claimed", tint: "green" });
  });
  it("says how much is left when part is claimed", () => {
    expect(claimCoverage({ damagedQty: "4.0000", claimedQty: "3.0000", unclaimedQty: "1.0000" })).toEqual({ label: "1 left to claim", tint: "amber" });
  });
  it("says not claimed when no claim covers the batch", () => {
    expect(claimCoverage({ damagedQty: "5.0000", claimedQty: "0.0000", unclaimedQty: "5.0000" })).toEqual({ label: "Not claimed", tint: "red" });
  });
});

describe("daysPastExpiryText", () => {
  it("words how long ago a batch expired, and says nothing for one still in date", () => {
    expect(daysPastExpiryText(-1)).toBe("1 day past expiry");
    expect(daysPastExpiryText(-30)).toBe("30 days past expiry");
    expect(daysPastExpiryText(0)).toBe("");
    expect(daysPastExpiryText(12)).toBe("");
    expect(daysPastExpiryText(undefined)).toBe("");
  });
});
