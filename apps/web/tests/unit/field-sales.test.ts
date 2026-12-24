import { describe, expect, it } from "vitest";
import { ApiError } from "@marunthagam/api-client";
import { isFresh, type SavedDay, type WaitingVisit } from "@/features/fieldSales/device";
import { acceptChanges, describeChange, estimate, isUnreachable, requestLines, searchSaved } from "@/features/fieldSales/utils";
import { workBranch } from "@/features/fieldSales/branch";
import { opensOffline } from "@/lib/offlinePage";

const priced = { itemId: "a", name: "Sample Tablet 500", code: "S1", rate: "80.0000", netRate: "72.0000", freeScheme: "10 + 1 free" };
const unpriced = { itemId: "b", name: "Sample Syrup", code: "S2" };

describe("field sales", () => {
  it("estimates exactly, and says when a line has no price on the phone", () => {
    expect(estimate([{ item: { ...priced, netRate: "0.1000" }, qty: "3" }])).toEqual({ total: "0.3000", partial: false });
    expect(estimate([{ item: priced, qty: "2" }, { item: unpriced, qty: "1" }])).toEqual({ total: "144.0000", partial: true });
    expect(estimate([{ item: priced, qty: "" }])).toEqual({ total: "0.0000", partial: false });
  });

  it("sends what the customer saw, and nothing for a line without a price", () => {
    expect(requestLines([{ item: priced, qty: " 5 " }, { item: unpriced, qty: "1" }])).toEqual([
      { itemId: "a", qty: "5", netRate: "72.0000", freeScheme: "10 + 1 free" },
      { itemId: "b", qty: "1", netRate: undefined, freeScheme: undefined },
    ]);
  });

  it("searches usual medicines first and never lists one twice", () => {
    const sheet = { usual: [priced] };
    expect(searchSaved(sheet, [unpriced, priced], "sample").map((i) => i.itemId)).toEqual(["a", "b"]);
    expect(searchSaved(sheet, [unpriced], "syrup s2").map((i) => i.itemId)).toEqual(["b"]);
    expect(searchSaved(undefined, [], "x")).toEqual([]);
  });

  it("accepting new prices keeps the visit's id and shows the new amounts", () => {
    const v: WaitingVisit = { userId: "u", customerName: "Example Medicals", lines: [{ item: priced, qty: "10" }], request: { id: "v1", customerId: "c", visitedAt: "2026-12-23T05:00:00Z" }, problem: { code: "FIELD_RATE_CHANGED", message: "x" } };
    const next = acceptChanges(v, [{ itemId: "a", name: "Sample Tablet 500", seenNetRate: "72.0000", netRate: "75.0000", seenFreeScheme: "10 + 1 free", freeScheme: null }]);
    expect(next.request.id).toBe("v1");
    expect(next.problem).toBeUndefined();
    expect(next.estimate).toBe("750.0000");
    expect(next.request.lines).toEqual([{ itemId: "a", qty: "10", netRate: "75.0000", freeScheme: undefined }]);
  });

  it("says what changed", () => {
    const base = { itemId: "a", name: "S", seenNetRate: "70.0000", netRate: "70.0000" };
    expect(describeChange({ ...base, netRate: "72.0000" })).toContain("is now");
    expect(describeChange({ ...base, seenFreeScheme: "10 + 1 free" })).toBe("the free offer has ended");
  });

  it("keeps a visit only when the API gave no answer", () => {
    expect([0, 401, 429, 503].map((s) => isUnreachable(new ApiError(s, {})))).toEqual([true, true, true, true]);
    expect([400, 403, 404, 409, 422].some((s) => isUnreachable(new ApiError(s, {})))).toBe(false);
  });

  it("a saved day expires", () => {
    const saved = { userId: "u", savedAt: "2026-12-23T00:00:00Z", me: { offlineHours: 24 }, day: {}, sheets: {}, names: [] } as unknown as SavedDay;
    expect(isFresh(saved, Date.parse("2026-12-23T23:59:00Z"))).toBe(true);
    expect(isFresh(saved, Date.parse("2026-12-24T00:00:00Z"))).toBe(false);
  });

  it("orders go to the picked branch when the person works there", () => {
    const me = { branches: [{ id: "1" }, { id: "2" }] };
    expect([workBranch(me, "2"), workBranch(me, "all"), workBranch({ branches: [] }, "2")]).toEqual(["2", "1", undefined]);
  });

  it("only this page opens without a connection", () => {
    expect([opensOffline("/wholesale/salesman-orders/"), opensOffline("/wholesale/orders/")]).toEqual([true, false]);
  });
});
