import type { PosBillRequest, PosQuote, SalesPrintView } from "@marunthagam/api-client";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { chunks, escposReceipt } from "@/features/quickBill/printer";
import { enqueue, fromEarlierDay, markQueued, queueBlock, queuedFor, removeQueued } from "@/features/quickBill/queue";
import { pair, receiptLines, wrap } from "@/features/quickBill/receipt";

const body: PosBillRequest = { branchId: "br", customerName: "Synthetic Patient", lines: [{ itemId: "i1", batchId: "b1", qty: "2" }], payments: [{ tender: "CASH", amount: "300" }] };
const quote: PosQuote = { onlineOnlyItemIds: [] };
const who = { id: "u1", tenantId: "t1" };
const bill = { key: "k1", userId: "u1", tenantId: "t1", queuedAt: "2026-12-24T06:00:00Z", total: "224.00", body };

beforeEach(() => {
  const store = new Map<string, string>();
  vi.stubGlobal("localStorage", { getItem: (k: string) => store.get(k) ?? null, setItem: (k: string, v: string) => store.set(k, v), removeItem: (k: string) => store.delete(k) });
  vi.stubGlobal("window", {});
});

describe("what may wait on the phone", () => {
  it("keeps only a bill the server priced that needs no server-only check", () => {
    expect(queueBlock(body, quote)).toBeNull();
    expect(queueBlock(body, undefined)).toMatch(/priced/);
    expect(queueBlock(body, { onlineOnlyItemIds: ["i1"] })).toMatch(/prescription/);
    for (const tender of ["CREDIT", "VOUCHER"]) expect(queueBlock({ ...body, payments: [{ tender, amount: "1" }] }, quote)).toMatch(/connection/);
    for (const extra of [{ partyId: "p" }, { prescriptionId: "p" }, { couponCode: "ABC" }, { services: [{ serviceId: "s", qty: "1" }] }, { walkIn: { mobile: "9876500000" } }]) {
      expect(queueBlock({ ...body, ...extra } as PosBillRequest, quote)).not.toBeNull();
    }
  });

  it("never writes a name to the phone, keeps one copy per bill and shows it only to who made it", () => {
    expect(enqueue(bill)).toBe(true);
    enqueue(bill);
    expect(localStorage.getItem("meno.quickbill.queue")).not.toContain("Synthetic Patient");
    expect(queuedFor(who)).toHaveLength(1);
    expect(queuedFor({ id: "u1", tenantId: "other" })).toEqual([]);
    expect(queuedFor({ id: "u2", tenantId: "t1" })).toEqual([]);
    markQueued("k1", "Out of stock.");
    expect(queuedFor(who)[0]!.problem).toBe("Out of stock.");
    removeQueued("k1");
    expect(queuedFor(who)).toEqual([]);
  });

  it("knows a bill kept on an earlier business day in India", () => {
    // 18:29 UTC is still the 24th in India; 18:31 UTC is already the 25th.
    expect(fromEarlierDay(bill, new Date("2026-12-24T18:29:00Z"))).toBe(false);
    expect(fromEarlierDay(bill, new Date("2026-12-24T18:31:00Z"))).toBe(true);
  });
});

describe("the receipt", () => {
  it("fits the paper and never cuts an amount", () => {
    expect(wrap("Feverfix 500 strip of ten tablets", 12)).toEqual(["Feverfix 500", "strip of ten", "tablets"]);
    expect(wrap("ABCDEFGHIJ", 4)).toEqual(["ABCD", "EFGH", "IJ"]);
    expect(wrap("one\ntwo", 10)).toEqual(["one", "two"]);
    expect(pair("A very long label indeed", "1,234.00", 16)).toBe("A very  1,234.00".slice(0, 16));
    expect(pair("GST", "24.00", 12)).toBe("GST    24.00");
  });

  it("carries the invoice's figures and marks a reprint", () => {
    const view: SalesPrintView = {
      letterhead: { tradeName: "Sample Medicals", gstin: "33ABCDE1234F1Z5" },
      invoice: { docNo: "INV/26-27/000001", docDate: "2026-12-24", sellerDl: "TN-1", lines: [{ itemName: "Feverfix 500", batchNo: "EARLY", qty: "2.0000", rate: "112.0000", lineTotal: "224.0000" }], totals: { gross: "224.0000", taxable: "200.0000", tax: "24.0000", net: "224.0000" } },
      taxSummary: [{ gstRate: "12.00", taxable: "200.0000", cgst: "12.0000", sgst: "12.0000", igst: "0.0000" }],
    };
    const lines = receiptLines(view, { copyNo: 2, duplicate: true }, 32, { changeDue: "76.00" });
    const text = lines.map((l) => l.text).join(" ");
    for (const part of ["Duplicate copy 2", "Sample Medicals", "GSTIN 33ABCDE1234F1Z5", "Drug licence TN-1", "TAX INVOICE", "INV/26-27/000001", "B EARLY", "224.00", "CGST", "76.00", "Rupees Two Hundred Twenty Four Only"]) expect(text).toContain(part);
    expect(lines.every((l) => l.text.length <= 32 && !/[^\x20-\x7e]/.test(l.text))).toBe(true);
  });

  it("is sent as ESC/POS in pieces the printer takes", () => {
    const bytes = escposReceipt([{ text: "Hi", center: true, bold: true }]);
    expect([...bytes.slice(0, 11)]).toEqual([0x1b, 0x40, 0x1b, 0x61, 1, 0x1b, 0x45, 1, 0x48, 0x69, 0x0a]);
    expect(chunks(bytes, 20).every((c) => c.length <= 20)).toBe(true);
    expect(chunks(bytes, 20).reduce((n, c) => n + c.length, 0)).toBe(bytes.length);
  });
});
