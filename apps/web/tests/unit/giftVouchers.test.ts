import { describe, expect, it } from "vitest";
import { emptyFlashSale, flashWhen, toFlashForm, toFlashRequest, voucherActions, voucherBadge } from "@/features/giftVouchers/utils";
import { VOUCHER_CODE_NEEDED, tenderPayments } from "@/features/pos/payment";

describe("gift vouchers", () => {
  it("refunds only what nobody used and closes only what has expired", () => {
    expect(voucherActions({ state: "ACTIVE", value: "500.00", balance: "500.00" })).toEqual({ refund: true, extend: true, close: false });
    expect(voucherActions({ state: "ACTIVE", value: "500.00", balance: "20.00" })).toEqual({ refund: false, extend: true, close: false });
    expect(voucherActions({ state: "EXPIRED", value: "500.00", balance: "20.00" })).toEqual({ refund: false, extend: true, close: true });
    expect(voucherActions({ state: "CLOSED", value: "500.00", balance: "0.00" })).toEqual({ refund: false, extend: false, close: false });
    expect(voucherBadge("CANCELLED").label).toBe("Refunded");
  });
  it("pays a bill only with a whole code", () => {
    const pay = (reference: string) => tenderPayments({ code: "VOUCHER", received: "", reference }, "112.00", false);
    expect(pay("ABCD")).toEqual({ problem: VOUCHER_CODE_NEEDED });
    expect(pay("abcd-efgh-jkmn")).toEqual({ payments: [{ tender: "VOUCHER", amount: "112.00", reference: "abcd-efgh-jkmn" }], change: "0.00" });
  });
  it("sends a flash sale as one stretch of time with a price for each medicine", () => {
    const form = { ...emptyFlashSale("2026-12-23", ""), name: "Night", fromTime: "20:00", validTo: "2026-12-24", toTime: "08:00", items: [{ id: "a", name: "A", price: "56" }] };
    const request = toFlashRequest(form);
    expect(request).toMatchObject({ kind: "FLASH", priority: 1, targets: [{ type: "ITEM", id: "a", price: "56" }] });
    expect(request.branchId).toBeUndefined();
    expect(toFlashForm({ ...request, targets: [{ type: "ITEM", id: "a", name: "A", price: "56" }] })).toEqual(form);
    expect(flashWhen(request)).toBe("23 Dec 2026, 20:00 – 24 Dec 2026, 08:00");
  });
});
