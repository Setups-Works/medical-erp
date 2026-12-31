import { describe, expect, it } from "vitest";
import type { OfflineCopy, WaitingBill } from "@/features/offline/types";
import { creditProblem, offlineTenders, searchCustomers } from "@/features/pos/offline/customers";
import { offlineQuote } from "@/features/pos/offline/engine";
import { refundOf, returnBody, soldBills } from "@/features/pos/offline/returns";

const NOW = new Date("2026-06-15T06:00:00Z");
const copy = (extras: object = {}): OfflineCopy => ({
  generatedAt: NOW.toISOString(), branchId: "branch", mrpInclusive: true, roundToRupee: true, maxAgeHours: 72, tenders: [{ code: "CASH", label: "Cash" }],
  items: [{ id: "m", name: "Medicine", unitsPerPack: "10", gstRate: "12", cessRate: "0", maxDiscountPct: "10", reservedQty: "0", batches: [{ id: "a", batchNo: "A", expiryDate: "2027-01-31", mrp: "112.00", rate: "112.00", onHandQty: "10" }] }],
  extras: {
    series: [], credit: { code: "CREDIT", label: "Credit" },
    customers: [{ id: "p", name: "Asha", phone: "9876500011", creditLeft: "300", maxDiscountPct: "5" }, { id: "q", name: "Bala" }],
    returns: { reasons: [{ code: "DAMAGED", label: "Damaged" }], approvalAbove: "500", bills: [{ id: "inv", key: "k-old", docNo: "INV/26-27/000001", docDate: "2026-06-14", lines: [{ lineNo: 1, itemName: "Medicine", batchNo: "A", qty: "3", returnedQty: "1", total: "100" }] }] },
    ...extras,
  },
});
const bill = (partyId: string | undefined, amount = "112.00", tender = "CREDIT") => ({ partyId, branchId: "branch", lines: [{ itemId: "m", batchId: "a", qty: "1" }], payments: [{ tender, amount }] });
const waiting = (key: string, body: object): WaitingBill => ({ key, payload: JSON.stringify(body), issuedAt: "2026-06-15T05:00:00Z" });

describe("saved customers without a connection", () => {
  it("finds them by name or phone, and offers credit only with customers", () => {
    expect(searchCustomers(copy(), "ash")?.map((c) => c.id)).toEqual(["p"]);
    expect(searchCustomers(copy(), "98765")?.map((c) => c.id)).toEqual(["p"]);
    expect(searchCustomers(copy({ customers: undefined }), "ash")).toBeNull();
    expect(offlineTenders(copy()).map((t) => t.code)).toEqual(["CASH", "CREDIT"]);
    expect(offlineTenders(copy({ customers: undefined })).map((t) => t.code)).toEqual(["CASH"]);
  });

  it("holds credit to what is left after the bills still waiting", () => {
    const first = [JSON.stringify(bill("p"))];
    expect(creditProblem(copy(), [], bill("p"))).toBeNull();
    expect(creditProblem(copy(), first, bill("p"))).toBeNull();
    expect(creditProblem(copy(), [...first, ...first], bill("p"))).toContain("76.00");
    expect(creditProblem(copy(), first, bill("q", "99999.00"))).toBeNull();
    expect(creditProblem(copy(), [], bill(undefined))).toContain("saved customer");
    expect(creditProblem(copy(), [], bill(undefined, "1.00", "CASH"))).toBeNull();
  });

  it("prices a customer it knows, within their own discount cap, and refuses one it doesn't", () => {
    const priced = (partyId: string, billDiscountPct?: string) => {
      const q = offlineQuote(copy(), new Map(), { ...bill(partyId), billDiscountPct }, NOW);
      return q.ok ? "OK" : q.code;
    };
    expect(priced("p", "5")).toBe("OK");
    expect(priced("p", "6")).toBe("OFFLINE_DISCOUNT_ABOVE_LIMIT");
    expect(priced("q", "6")).toBe("OK");
    expect(priced("x")).toBe("OFFLINE_CUSTOMER");
  });
});

describe("goods taken back without a connection", () => {
  const sold = { ...bill(undefined, "112.00", "CASH"), offline: { docNo: "D1/26-27/00001", total: "112.00", lines: [{ name: "Medicine", batchNo: "A", qty: "1", total: "112.00" }] } };

  it("lists waiting bills and the copy's, less what already came back", () => {
    const list = soldBills(copy(), [waiting("k1", sold), waiting("k2", { ...sold, payments: [{ tender: "CREDIT", amount: "112.00" }] })])!;
    expect(list.map((b) => [b.docNo, b.lines[0]!.left])).toEqual([["D1/26-27/00001", "1"], ["INV/26-27/000001", "2"]]);
    const back = (billKey: string, qty: string) => waiting(`r-${billKey}`, { kind: "RETURN", billKey, returnLines: [{ lineNo: 1, qty }] });
    expect(soldBills(copy(), [waiting("k1", sold), back("k1", "1"), back("k-old", "0.5")])!.map((b) => b.lines[0]!.left)).toEqual(["1.5"]);
    // A bill sent a moment ago is in both until the queue is read again: once is enough.
    expect(soldBills(copy(), [waiting("k-old", sold)])!).toHaveLength(1);
    expect(soldBills(copy({ returns: undefined }), [])).toBeNull();
  });

  it("gives back the line's share as the server works it out", () => {
    const [old] = soldBills(copy(), [])!;
    const refund = refundOf(copy(), old!, [{ lineNo: 1, qty: "1", saleable: false }]);
    expect(refund).toMatchObject({ total: "33.33" });
    if ("problem" in refund) return;
    expect(returnBody("branch", old!, "DAMAGED", refund)).toEqual({ kind: "RETURN", branchId: "branch", invoiceId: "inv", billKey: "k-old", reasonCode: "DAMAGED", returnLines: [{ lineNo: 1, qty: "1", saleable: false }] });
  });

  it.each([["", "Enter how much"], ["0", "above 0"], ["2.5", "Only 2"], ["x", "above 0"]])("refuses a quantity of '%s'", (qty, why) => {
    expect(refundOf(copy(), soldBills(copy(), [])![0]!, [{ lineNo: 1, qty, saleable: true }])).toMatchObject({ problem: expect.stringContaining(why) });
  });

  it("refuses a value that needs a second person", () => {
    const c = copy();
    c.extras!.returns!.approvalAbove = "30";
    expect(refundOf(c, soldBills(c, [])![0]!, [{ lineNo: 1, qty: "1", saleable: true }])).toMatchObject({ problem: expect.stringContaining("approval") });
  });
});
