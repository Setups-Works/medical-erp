import { describe, expect, it } from "vitest";
import type { PosConversion, PosItem } from "@marunthagam/api-client";
import { customerContactForm, serviceItemForm, toCustomerContact } from "@marunthagam/validation";
import { applyConversions, billBody, type CartLine } from "@/features/pos/cart";
import { notesBody, notesProblem, NO_NOTES } from "@/features/pos/patient";
import { tenderPayments, upiLink } from "@/features/pos/payment";

const item = (id: string, name: string): PosItem => ({ id, name, unitsPerPack: "10", batches: [{ id: `${id}-b`, batchNo: "B1", expiryDate: "2028-01-31", mrp: "100.00", rate: "100.00", onHandQty: "5" }] });
const line = (id: string, extra: Partial<CartLine> = {}): CartLine => {
  const i = item(id, `Medicine ${id}`);
  return { key: `line-${id}`, item: i, batch: i.batches![0]!, qty: "2", loose: false, discountPct: "5", fefoReason: "", ...extra };
};
const swap = (at: number, from: string, extra: Partial<PosConversion> = {}): PosConversion => ({ line: at, fromItemId: from, fromName: `Medicine ${from}`, item: item("cheap", "Cheaper"), batchId: "cheap-b", qty: "2", saving: "10.00", ...extra });

describe("bill body", () => {
  it("sends a bill of services only, and none for an empty bill or a wrong quantity", () => {
    expect(billBody("b", [], "", "", "")).toBeNull();
    expect(billBody("b", [], "", "", "", [{ serviceId: "s", name: "Check", qty: "0" }])).toBeNull();
    expect(billBody("b", [], "", "", "", [{ serviceId: "s", name: "Check", qty: "2" }])).toMatchObject({ lines: [], services: [{ serviceId: "s", qty: "2" }] });
    expect(billBody("b", [line("a")], "", "", "")?.services).toBeUndefined();
  });

  it("says what a switched line replaced", () => {
    expect(billBody("b", [line("a", { convertedFrom: { id: "old", name: "Old" } })], "", "", "")?.lines[0]?.convertedFromItemId).toBe("old");
  });
});

describe("lower-price equivalents (POS-23)", () => {
  it("switches only the confirmed lines and keeps their key", () => {
    const [first, second] = applyConversions([line("a"), line("b")], [swap(1, "b")]);
    expect(first?.item.id).toBe("a");
    expect(second).toMatchObject({ key: "line-b", item: { id: "cheap" }, qty: "2", loose: false, discountPct: "", convertedFrom: { id: "b", name: "Medicine b" } });
  });

  it("keeps loose units loose, remembers the first medicine asked for, and ignores a swap for another line", () => {
    expect(applyConversions([line("a")], [swap(0, "a", { qty: undefined, looseQty: "7" })])[0]).toMatchObject({ qty: "7", loose: true });
    expect(applyConversions([line("a", { convertedFrom: { id: "first", name: "First" } })], [swap(0, "a")])[0]?.convertedFrom?.id).toBe("first");
    expect(applyConversions([line("a")], [swap(0, "z")])[0]?.item.id).toBe("a");
  });
});

describe("UPI link (POS-08)", () => {
  it("carries the exact amount and escapes the name", () => {
    expect(upiLink("shop@okbank", "Test & Sons", "224")).toBe("upi://pay?pa=shop%40okbank&pn=Test%20%26%20Sons&am=224.00&cu=INR");
  });
  it("is absent without a UPI ID, a price or anything to pay", () => {
    expect(upiLink("", "Shop", "10.00")).toBeNull();
    expect(upiLink("shop@okbank", "Shop", undefined)).toBeNull();
    expect(upiLink("shop@okbank", "Shop", "0.00")).toBeNull();
  });
});

describe("a bill paid online (POS-08)", () => {
  const paid = { code: "UPI", received: "", reference: "pay_1", paid: "84.00" };
  it("carries the payment id, and stops when the bill no longer matches the money", () => {
    expect(tenderPayments(paid, "84.0000", false)).toEqual({ payments: [{ tender: "UPI", amount: "84.00", reference: "pay_1" }], change: "0.00" });
    expect(tenderPayments(paid, "90.00", false)).toHaveProperty("problem");
  });
});

describe("notes of a new customer (POS-31)", () => {
  it("need consent only when something is typed", () => {
    expect(notesProblem(NO_NOTES)).toBeNull();
    expect(notesProblem({ ...NO_NOTES, allergies: "Synthetic" })).toMatch(/agree/);
    expect(notesProblem({ ...NO_NOTES, allergies: "Synthetic", consent: true })).toBeNull();
    expect(notesProblem({ ...NO_NOTES, age: "121", consent: true })).toMatch(/age/);
  });
  it("keep a birth year, not an age", () => {
    expect(notesBody({ ...NO_NOTES, age: "40", consent: true }, 2026)).toMatchObject({ birthYear: 1986, consent: true });
  });
});

describe("forms", () => {
  const contact = { name: "Synthetic Person", mobile: "+91 98765 00001", line1: "", line2: "", pincode: "", stateCode: "", district: "", city: "" };
  it("a customer may stay without an address, but not with half of one", () => {
    const ok = customerContactForm.safeParse(contact);
    expect(ok.success && toCustomerContact(ok.data, "BILLING")).toEqual({ name: "Synthetic Person", mobile: "9876500001", address: undefined });
    const half = customerContactForm.safeParse({ ...contact, line1: "1 Example Street" });
    expect(half.error?.issues.map((i) => i.path[0])).toEqual(["pincode", "stateCode", "city"]);
  });
  it("a service needs a SAC, a price, and a GST rate unless it is exempt", () => {
    const service = { name: "Check", sacCode: "999316", rate: "50", gstExempt: false, gstRate: "18", active: true };
    expect(serviceItemForm.safeParse(service).success).toBe(true);
    expect(serviceItemForm.safeParse({ ...service, gstRate: "" }).success).toBe(false);
    expect(serviceItemForm.safeParse({ ...service, gstRate: "", gstExempt: true }).success).toBe(true);
    expect(serviceItemForm.safeParse({ ...service, sacCode: "300490" }).success).toBe(false);
    expect(serviceItemForm.safeParse({ ...service, rate: "0" }).success).toBe(false);
  });
});
