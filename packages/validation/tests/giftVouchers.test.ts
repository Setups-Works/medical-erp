import { describe, expect, it } from "vitest";
import { flashSaleForm, giftVoucherExtendForm, giftVoucherForm, giftVoucherRefundForm, voucherCode } from "../src/giftVouchers";

const today = "2026-12-23";
const sale = { branchId: "b", value: "500", tender: "CASH", reference: "", recipient: "", expiresOn: "2027-12-23" };
const flash = { name: "Night", branchId: "", validFrom: "2026-12-23", fromTime: "20:00", validTo: "2026-12-24", toTime: "08:00", combinable: true, maxUses: "", maxUsesPerCustomer: "", active: true, items: [{ id: "a", name: "A", price: "56" }] };

describe("gift vouchers", () => {
  it("reads a code however it was typed", () => {
    expect(voucherCode(" abcd-efgh jkmn ")).toBe("ABCDEFGHJKMN");
    expect(voucherCode("ABCD-EFGH-JKM0")).toBeNull();
    expect(voucherCode("ABCD")).toBeNull();
  });
  it("keeps a sale inside the business's limit and after today", () => {
    const form = giftVoucherForm("10000", today);
    expect(form.safeParse(sale).success).toBe(true);
    for (const wrong of [{ value: "0" }, { value: "10000.01" }, { value: "1.234" }, { expiresOn: today }, { tender: "" }, { branchId: "" }, { recipient: "a\nb" }]) expect(form.safeParse({ ...sale, ...wrong }).success).toBe(false);
  });
  it("needs a reason to refund or extend", () => {
    expect(giftVoucherRefundForm.safeParse({ tender: "CASH", reference: "", reason: "no" }).success).toBe(false);
    expect(giftVoucherExtendForm("2026-12-01", today).safeParse({ expiresOn: today, reason: "Was ill" }).success).toBe(false);
    expect(giftVoucherExtendForm("2026-12-01", today).safeParse({ expiresOn: "2026-12-24", reason: "Was ill" }).success).toBe(true);
  });
  it("runs a flash sale over midnight but never backwards, with a price for every medicine", () => {
    expect(flashSaleForm.safeParse(flash).success).toBe(true);
    for (const wrong of [{ validTo: "2026-12-23" }, { fromTime: "" }, { items: [] }, { items: [{ id: "a", name: "A", price: "0" }] }]) expect(flashSaleForm.safeParse({ ...flash, ...wrong }).success).toBe(false);
  });
});
