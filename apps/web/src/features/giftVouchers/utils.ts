import type { GiftVoucher, Offer, OfferRequest } from "@marunthagam/api-client";
import { formatDate, type Tint } from "@marunthagam/ui";
import type { FlashSaleValues } from "@marunthagam/validation";

export const VOUCHER_VIEW = "sales.voucher.view";
export const VOUCHER_MANAGE = "sales.voucher.manage";
export const ALL = "ALL";
/** The pharmacy's calendar day (the API judges the days with the same zone). */
export const BUSINESS_ZONE = "Asia/Kolkata";

/** The closed list of the API's contract (GiftVoucherRules.State). */
const STATES: Record<string, { label: string; tint: Tint }> = {
  ACTIVE: { label: "Active", tint: "green" },
  USED: { label: "Used up", tint: "slate" },
  EXPIRED: { label: "Expired", tint: "amber" },
  CANCELLED: { label: "Refunded", tint: "slate" },
  CLOSED: { label: "Closed", tint: "slate" },
};
export const STATE_OPTIONS = [{ value: ALL, label: "All" }, ...Object.entries(STATES).map(([value, s]) => ({ value, label: s.label }))];
export const voucherBadge = (state: string | undefined) => STATES[state ?? ""] ?? { label: "", tint: "slate" as Tint };

const ENTRIES: Record<string, string> = { SALE: "Sold", RETURN: "Kept from a sales return", REDEEM: "Paid a bill", REFUND: "Money given back", EXPIRE: "Expired balance taken as income" };
export const entryLabel = (kind: string | undefined) => ENTRIES[kind ?? ""] ?? "";

/** What can still be done: a refund only while nothing was spent (what is left of an exchanged return at any time), closing only once expired. */
export function voucherActions(v: GiftVoucher) {
  const open = v.state === "ACTIVE" || v.state === "EXPIRED";
  return { refund: open && Number(v.balance) > 0 && (v.fromReturn === true || v.balance === v.value), extend: open, close: v.state === "EXPIRED" };
}

/** "23 Dec 2026, 20:00 – 24 Dec 2026, 08:00" */
export const flashWhen = (o: Offer) => `${formatDate(o.validFrom ?? "")}, ${o.fromTime ?? ""} – ${formatDate(o.validTo ?? "")}, ${o.toTime ?? ""}`;

const text = (v: number | null | undefined) => (v === undefined || v === null ? "" : String(v));

export const emptyFlashSale = (today: string, branchId: string): FlashSaleValues => ({
  name: "", branchId, validFrom: today, fromTime: "", validTo: today, toTime: "", combinable: true, maxUses: "", maxUsesPerCustomer: "", active: true, items: [],
});

export const toFlashForm = (o: Offer): FlashSaleValues => ({
  name: o.name ?? "", branchId: o.branchId ?? "", validFrom: o.validFrom ?? "", fromTime: o.fromTime ?? "", validTo: o.validTo ?? "", toTime: o.toTime ?? "", combinable: o.combinable ?? true,
  maxUses: text(o.maxUses), maxUsesPerCustomer: text(o.maxUsesPerCustomer), active: o.active ?? true, items: (o.targets ?? []).map((t) => ({ id: t.id ?? "", name: t.name ?? "", price: t.price ?? "" })),
});

const whole = (v: string) => (v ? Number(v) : undefined);

/** A flash sale is an offer of its own kind; it is worked out before the others, so its order is always 1. */
export const toFlashRequest = (v: FlashSaleValues): OfferRequest => ({
  name: v.name, kind: "FLASH", branchId: v.branchId || undefined, priority: 1, combinable: v.combinable, validFrom: v.validFrom, fromTime: v.fromTime, validTo: v.validTo, toTime: v.toTime,
  maxUses: whole(v.maxUses), maxUsesPerCustomer: whole(v.maxUsesPerCustomer), active: v.active, targets: v.items.map((i) => ({ type: "ITEM", id: i.id, price: i.price })),
});
