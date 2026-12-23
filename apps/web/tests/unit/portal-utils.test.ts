import { describe, expect, it } from "vitest";
import { accessStatus, describeItem, portalOrderStatus, portalStock } from "@/features/portal/utils";

describe("retailer portal wording", () => {
  it("shows a quantity only when the distributor shares it", () => {
    expect(portalStock({ stockQty: "40", inStock: true })).toBe("40 in stock");
    expect(portalStock({ inStock: true })).toBe("In stock");
    expect(portalStock({ inStock: false })).toBe("Out of stock");
  });
  it("describes a medicine by what it costs this shop", () => {
    const text = describeItem({ packLabel: "strip of 10", netRate: "72.0000", discountName: "Festive offer", discountPct: "10", freeScheme: "10 + 1 free", inStock: true });
    expect(text).toContain("72.00 each");
    expect(text).toContain("10% off (Festive offer) · 10 + 1 free · In stock");
  });
  it("names each status", () => {
    expect(portalOrderStatus("SENT").label).toBe("Waiting for an answer");
    expect(portalOrderStatus("CANCELLED").label).toBe("Cancelled");
    expect(accessStatus("ACTIVE").label).toBe("Can order");
    expect(accessStatus("EXPIRED").label).toBe("Link expired");
  });
});
