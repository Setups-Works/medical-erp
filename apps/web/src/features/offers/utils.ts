import type { Offer, OfferRequest } from "@marunthagam/api-client";
import { formatDate, type Tint } from "@marunthagam/ui";
import type { OfferValues } from "@marunthagam/validation";

export const OFFER_VIEW = "pricing.offer.view";
export const OFFER_MANAGE = "pricing.offer.manage";
/** Select options can't be empty, so "everything" has its own value. */
export const ALL = "ALL";

/** The closed lists of the API's contract (OfferRules), not business option lists. */
export const KIND_OPTIONS = [
  { value: "ITEM", label: "On medicines" },
  { value: "BILL", label: "On the whole bill" },
  { value: "BUY_GET", label: "Buy some, get some" },
  { value: "COMBO", label: "Combo" },
];
export const STATE_OPTIONS = [
  { value: ALL, label: "All" },
  { value: "CURRENT", label: "Running" },
  { value: "UPCOMING", label: "Upcoming" },
  { value: "ENDED", label: "Ended" },
  { value: "OFF", label: "Off" },
];
export const WEEKDAYS = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"];
const EVERY_DAY = [1, 2, 3, 4, 5, 6, 7];

export const kindLabel = (kind: string | undefined) => KIND_OPTIONS.find((k) => k.value === kind)?.label ?? "";

export function stateBadge(state: string | undefined): { label: string; tint: Tint } {
  const label = STATE_OPTIONS.find((s) => s.value === state)?.label ?? "";
  return { label, tint: state === "CURRENT" ? "green" : state === "UPCOMING" ? "blue" : "slate" };
}

/** When and for whom, in one line: "1 Dec 2026 – 31 Dec 2026 · Sat, Sun · 18:00–21:00 · Regulars". */
export function whenText(o: Offer): string {
  const from = o.validFrom ? formatDate(o.validFrom) : "";
  const days = o.weekdays ?? [];
  return [
    o.validTo ? `${from} – ${formatDate(o.validTo)}` : `From ${from}`,
    days.length > 0 && days.length < 7 && days.map((d) => WEEKDAYS[d - 1]).join(", "),
    o.fromTime && `${o.fromTime}–${o.toTime}`,
  ]
    .filter(Boolean)
    .join(" · ");
}

export function emptyOffer(today: string): OfferValues {
  return {
    name: "", kind: "ITEM", branchId: "", priority: "10", combinable: true, benefit: "PERCENT", value: "", maxDiscount: "", minBill: "", minQty: "", buyQty: "", getQty: "", nearExpiryDays: "",
    validFrom: today, validTo: "", weekdays: EVERY_DAY, fromTime: "", toTime: "", segmentId: "", spendDays: "", spendMin: "", couponCode: "", maxUses: "", maxUsesPerCustomer: "", targets: [], active: true,
  };
}

const text = (v: string | number | null | undefined) => (v === undefined || v === null ? "" : String(v));

export function toForm(o: Offer): OfferValues {
  return {
    name: o.name ?? "",
    kind: (o.kind ?? "ITEM") as OfferValues["kind"],
    branchId: o.branchId ?? "",
    priority: text(o.priority),
    combinable: o.combinable ?? true,
    benefit: o.benefit === "AMOUNT" ? "AMOUNT" : "PERCENT",
    value: o.value ?? "",
    maxDiscount: o.maxDiscount ?? "",
    minBill: o.minBill ?? "",
    minQty: text(o.minQty),
    buyQty: text(o.buyQty),
    getQty: text(o.getQty),
    nearExpiryDays: text(o.nearExpiryDays),
    validFrom: o.validFrom ?? "",
    validTo: o.validTo ?? "",
    weekdays: o.weekdays?.length ? o.weekdays : EVERY_DAY,
    fromTime: o.fromTime ?? "",
    toTime: o.toTime ?? "",
    segmentId: o.segmentId ?? "",
    spendDays: text(o.spendDays),
    spendMin: o.spendMin ?? "",
    couponCode: o.couponCode ?? "",
    maxUses: text(o.maxUses),
    maxUsesPerCustomer: text(o.maxUsesPerCustomer),
    targets: (o.targets ?? []).map((t) => ({ type: t.type as "ITEM" | "CATEGORY" | "MANUFACTURER", id: t.id ?? "", name: t.name ?? "", qty: text(t.qty), reward: t.reward ?? false })),
    active: o.active ?? true,
  };
}

const whole = (v: string) => (v ? Number(v) : undefined);

/** Only what the kind uses is sent, so a value typed for another kind never gets saved. */
export function toRequest(v: OfferValues): OfferRequest {
  const bill = v.kind === "BILL";
  const combo = v.kind === "COMBO";
  const targets = bill ? [] : v.targets.filter((t) => (combo ? t.type === "ITEM" && !t.reward : v.kind === "BUY_GET" || !t.reward));
  return {
    name: v.name,
    kind: v.kind,
    branchId: v.branchId || undefined,
    priority: Number(v.priority),
    combinable: v.combinable,
    benefit: v.kind === "BUY_GET" ? undefined : v.benefit,
    value: v.value,
    maxDiscount: v.maxDiscount || undefined,
    minBill: v.minBill || undefined,
    minQty: v.kind === "ITEM" ? whole(v.minQty) : undefined,
    buyQty: v.kind === "BUY_GET" ? whole(v.buyQty) : undefined,
    getQty: v.kind === "BUY_GET" ? whole(v.getQty) : undefined,
    nearExpiryDays: v.kind === "ITEM" ? whole(v.nearExpiryDays) : undefined,
    validFrom: v.validFrom,
    validTo: v.validTo || undefined,
    weekdays: v.weekdays,
    fromTime: v.fromTime || undefined,
    toTime: v.toTime || undefined,
    segmentId: v.segmentId || undefined,
    spendDays: whole(v.spendDays),
    spendMin: v.spendMin || undefined,
    couponCode: v.couponCode ? v.couponCode.toUpperCase() : undefined,
    maxUses: whole(v.maxUses),
    maxUsesPerCustomer: whole(v.maxUsesPerCustomer),
    targets: targets.map((t) => ({ type: t.type, id: t.id, qty: combo ? Number(t.qty) : undefined, reward: t.reward })),
    active: v.active,
  };
}
