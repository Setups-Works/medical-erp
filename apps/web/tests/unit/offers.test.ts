import { describe, expect, it } from "vitest";
import { emptyOffer, stateBadge, toForm, toRequest, whenText } from "@/features/offers/utils";

const target = (id: string, more = {}) => ({ type: "ITEM" as const, id, name: id, qty: "", reward: false, ...more });

describe("offers", () => {
  it("sends only what the kind uses", () => {
    const typed = { ...emptyOffer("2026-12-01"), name: "A", value: "10", minQty: "3", buyQty: "2", getQty: "1", nearExpiryDays: "60", couponCode: "save", targets: [target("a", { qty: "2" }), target("b", { reward: true })] };
    const item = toRequest({ ...typed, kind: "ITEM" });
    expect(item).toMatchObject({ minQty: 3, nearExpiryDays: 60, couponCode: "SAVE", benefit: "PERCENT" });
    expect(item.buyQty).toBeUndefined();
    expect(item.targets).toHaveLength(1);
    expect(toRequest({ ...typed, kind: "BILL" }).targets).toEqual([]);
    const buy = toRequest({ ...typed, kind: "BUY_GET" });
    expect(buy).toMatchObject({ buyQty: 2, getQty: 1 });
    expect(buy.minQty).toBeUndefined();
    expect(buy.benefit).toBeUndefined();
    expect(buy.targets).toHaveLength(2);
    expect(toRequest({ ...typed, kind: "COMBO" }).targets).toEqual([{ type: "ITEM", id: "a", qty: 2, reward: false }]);
  });
  it("opens a saved offer as it was", () => {
    const form = toForm({ name: "A", kind: "BILL", priority: 5, value: "10", validFrom: "2026-12-01", weekdays: [6, 7], combinable: false, active: true });
    expect(form).toMatchObject({ priority: "5", weekdays: [6, 7], combinable: false, minBill: "", segmentId: "" });
    expect(toRequest(form)).toMatchObject({ priority: 5, weekdays: [6, 7], combinable: false });
  });
  it("says when it runs", () => {
    expect(whenText({ validFrom: "2026-12-01", weekdays: [6, 7], fromTime: "18:00", toTime: "21:00" })).toBe("From 01 Dec 2026 · Sat, Sun · 18:00–21:00");
    expect(whenText({ validFrom: "2026-12-01", validTo: "2026-12-31", weekdays: [1, 2, 3, 4, 5, 6, 7] })).toBe("01 Dec 2026 – 31 Dec 2026");
    expect(stateBadge("CURRENT").label).toBe("Running");
  });
});
