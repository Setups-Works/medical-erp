import { describe, expect, it } from "vitest";
import type { OfflineCatalogue, PosBillRequest } from "@marunthagam/api-client";
import { blockedOffline, businessDate, catalogueProblem, offlineQuote, offlineWarnings, searchOffline, takenByBills } from "@/features/pos/offline/engine";
import vectors from "../../../../contracts/test-vectors/pricing/counter.json";

const NOW = new Date("2026-06-15T06:00:00Z");
const PARA = "0192f3a4-0000-7000-8000-00000000000a";
const IBU = "0192f3a4-0000-7000-8000-00000000000b";

const batch = (id: string, expiryDate: string, onHandQty = "10") => ({ id, batchNo: id.toUpperCase(), expiryDate, mrp: "112.00", rate: "112.00", onHandQty });

const item = (over: Partial<NonNullable<OfflineCatalogue["items"]>[number]> = {}) => ({
  id: PARA, code: "PARA", name: "Paracetamol 500", composition: "Paracetamol 500 mg", unitsPerPack: "10", gstRate: "12", cessRate: "0",
  maxDiscountPct: "10", reservedQty: "0", salts: ["paracetamol"], barcodes: ["890001"], batches: [batch("a", "2027-01-31"), batch("b", "2027-12-31")], ...over,
});

const copy = (over: Partial<OfflineCatalogue> = {}): OfflineCatalogue => ({
  generatedAt: NOW.toISOString(), branchId: "branch", mrpInclusive: true, roundToRupee: true, looseSale: true, fefoDefault: true, fefoOverride: false,
  expiryBlockDays: 0, maxAgeHours: 72, safetyMode: "WARN", items: [item()], interactions: [], ...over,
});

const bill = (lines: Partial<PosBillRequest["lines"][number]>[], over: Partial<PosBillRequest> = {}): PosBillRequest => ({
  branchId: "branch", payments: [], ...over,
  lines: lines.map((l) => ({ itemId: PARA, batchId: "a", qty: "1", ...l })) as PosBillRequest["lines"],
});

const codeOf = (c: OfflineCatalogue, b: PosBillRequest, taken = new Map()) => {
  const q = offlineQuote(c, taken, b, NOW);
  return q.ok ? "OK" : q.code;
};

describe("the offline quote matches the shared vectors", () => {
  it.each(vectors.map((v) => [v.name, v] as const))("%s", (_name, v) => {
    const lines = v.input.lines as { packRate: string; packMrp: string; unitsPerPack?: string; qty?: string; looseQty?: string; discountPct?: string; billDiscountPct?: string; gstRate: string; cessPct?: string }[];
    const billPct = lines[0]?.billDiscountPct;
    const c = copy({
      mrpInclusive: v.input.mode === "MRP_INCLUSIVE", roundToRupee: v.input.roundToRupee,
      items: lines.map((l, i) => item({
        id: `item-${i}`, name: `Item ${i}`, unitsPerPack: l.unitsPerPack ?? "1", gstRate: l.gstRate, cessRate: l.cessPct ?? "0", maxDiscountPct: "100",
        batches: [{ id: `batch-${i}`, batchNo: "B", expiryDate: "2028-01-31", mrp: l.packMrp, rate: l.packRate, onHandQty: "100000" }],
      })),
    });
    const quoted = offlineQuote(c, new Map(), bill(lines.map((l, i) => ({ itemId: `item-${i}`, batchId: `batch-${i}`, qty: l.qty, looseQty: l.looseQty, discountPct: l.discountPct })), { billDiscountPct: billPct }), NOW);
    // A vector that shows the "above MRP" flag is refused at the counter.
    if (v.expected.lines.some((l) => l.aboveMrp)) return expect(quoted).toMatchObject({ ok: false, code: "OFFLINE_ABOVE_MRP" });
    expect(quoted.ok).toBe(true);
    if (!quoted.ok) return;
    expect(quoted.quote.totals).toMatchObject(v.expected.totals);
    quoted.quote.lines?.forEach((l, i) => expect(l).toMatchObject({ total: v.expected.lines[i]!.total, taxable: v.expected.lines[i]!.taxable, gst: v.expected.lines[i]!.gst }));
  });
});

describe("what the counter refuses without the server", () => {
  it.each([
    ["a saved customer", bill([{}], { partyId: "p" }), "OFFLINE_CUSTOMER"],
    ["a coupon", bill([{}], { couponCode: "X" }), "OFFLINE_COUPON"],
    ["a prescription", bill([{}], { prescriptionId: "rx" }), "OFFLINE_PRESCRIPTION"],
    ["a service", bill([{}], { services: [{ serviceId: "s", qty: "1" }] }), "OFFLINE_SERVICES"],
    ["an empty bill", bill([]), "OFFLINE_EMPTY"],
    ["no quantity", bill([{ qty: "0" }]), "OFFLINE_QTY"],
    ["more than the batch holds", bill([{ qty: "11" }]), "OFFLINE_STOCK_SHORT"],
    ["two lines that together exceed the batch", bill([{ qty: "6" }, { qty: "5" }]), "OFFLINE_STOCK_SHORT"],
    ["a discount above the limit", bill([{ discountPct: "11" }]), "OFFLINE_DISCOUNT_ABOVE_LIMIT"],
    ["line and bill discounts that together exceed it", bill([{ discountPct: "6" }], { billDiscountPct: "6" }), "OFFLINE_DISCOUNT_ABOVE_LIMIT"],
    ["a later batch without a reason", bill([{ batchId: "b" }]), "OFFLINE_FEFO_REASON"],
    ["a later batch without the permission", bill([{ batchId: "b", fefoReason: "asked" }]), "OFFLINE_FEFO_PERMISSION"],
    ["a medicine that isn't in the copy", bill([{ itemId: IBU }]), "OFFLINE_ITEM_UNKNOWN"],
  ])("%s", (_name, body, code) => expect(codeOf(copy(), body)).toBe(code));

  it.each(["PRESCRIPTION", "REGISTER", "NO_TAX_RATE"])("a medicine marked %s", (blockReason) =>
    expect(codeOf(copy({ items: [item({ blockReason })] }), bill([{}]))).toBe(`OFFLINE_${blockReason}`));

  it("a medicine whose rate has ended, reserved stock, and loose sale when it is off", () => {
    expect(codeOf(copy({ items: [item({ rateValidTo: "2026-06-14" })] }), bill([{}]))).toBe("OFFLINE_RATE_CHANGED");
    expect(codeOf(copy({ items: [item({ reservedQty: "19" })] }), bill([{ qty: "2" }]))).toBe("OFFLINE_STOCK_RESERVED");
    expect(codeOf(copy({ looseSale: false }), bill([{ qty: "", looseQty: "3" }]))).toBe("OFFLINE_LOOSE");
    expect(codeOf(copy(), bill([{ qty: "", looseQty: "3" }]))).toBe("OK");
  });

  it("an old copy, and a clock set back", () => {
    expect(catalogueProblem(copy(), new Date("2026-06-18T07:00:00Z"))).toContain("too old");
    expect(catalogueProblem(copy(), new Date("2026-06-14T00:00:00Z"))).toContain("date looks wrong");
    expect(catalogueProblem(copy(), NOW)).toBeNull();
    expect(blockedOffline(copy(), [PARA], NOW)).toBeNull();
  });

  it("takes the business day in India", () => expect(businessDate(new Date("2026-06-15T20:00:00Z"))).toBe("2026-06-16"));
});

describe("stock held by waiting bills", () => {
  const waiting = [JSON.stringify(bill([{ qty: "4" }])), JSON.stringify(bill([{ qty: undefined, looseQty: "15" }])), "not json"];

  it("is taken off the copy, loose units as part of a pack", () => {
    const c = copy();
    const taken = takenByBills(c, waiting);
    expect(taken.get("a")?.toString()).toBe("5.5");
    expect(searchOffline(c, taken, "para", NOW).items?.[0]?.batches?.[0]?.onHandQty).toBe("4.5");
    expect(codeOf(c, bill([{ qty: "5" }]), taken)).toBe("OFFLINE_STOCK_SHORT");
    expect(codeOf(c, bill([{ qty: "4" }]), taken)).toBe("OK");
  });

  it("hides expired batches and those inside the block window", () => {
    const c = copy({ expiryBlockDays: 30, items: [item({ batches: [batch("x", "2026-06-20"), batch("y", "2026-05-31"), batch("z", "2027-01-31")] })] });
    expect(searchOffline(c, new Map(), "para", NOW).items?.[0]?.batches?.map((b) => b.id)).toEqual(["z"]);
  });
});

describe("search", () => {
  const c = copy({ items: [item(), item({ id: IBU, code: "IBU", name: "Ibuprofen", composition: "Ibuprofen with paracetamol", barcodes: ["890002"] })] });
  it("finds by barcode, then names that start with the words, then ones that hold them", () => {
    expect(searchOffline(c, new Map(), "890002", NOW).items?.map((i) => [i.code, i.barcodeMatch])).toEqual([["IBU", true]]);
    expect(searchOffline(c, new Map(), "paracetamol", NOW).items?.map((i) => i.code)).toEqual(["PARA", "IBU"]);
    expect(searchOffline(c, new Map(), "p", NOW).items).toEqual([]);
  });
});

describe("safety warnings", () => {
  const two = [item(), item({ id: IBU, name: "Crocin", salts: ["paracetamol", "ibuprofen"] })];
  const c = copy({ items: two, interactions: [{ salt: "paracetamol", otherSalt: "ibuprofen" }] });

  it("uses the server's keys for a repeated salt and a listed interaction", () => {
    expect(offlineWarnings(c, [IBU, PARA]).map((w) => w.key)).toEqual([`DUPLICATE:paracetamol:${PARA}:${IBU}`, `INTERACTION:${PARA}:${IBU}`]);
  });
  it("says nothing when the business switched warnings off or there is one medicine", () => {
    expect(offlineWarnings({ ...c, safetyMode: "OFF" }, [IBU, PARA])).toEqual([]);
    expect(offlineWarnings(c, [PARA])).toEqual([]);
  });
});
