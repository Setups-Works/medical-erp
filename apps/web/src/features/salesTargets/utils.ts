import type { SalesTarget, SalesTargetCreateRequest, SalesTargetUpdateRequest } from "@marunthagam/api-client";
import { formatMoney, type SelectOption, type Tint } from "@marunthagam/ui";
import type { SalesTargetValues } from "@marunthagam/validation";

export type TargetScope = SalesTargetCreateRequest["scope"];

/** Select options can't be empty text, so "none" / "all" choices use this and are mapped back. */
export const NONE = "NONE";

export const SCOPE_OPTIONS: readonly (SelectOption & { value: TargetScope })[] = [
  { value: "SALESMAN", label: "Salesman" },
  { value: "AREA", label: "Area" },
  { value: "COMPANY", label: "Company" },
  { value: "PRODUCT", label: "Medicine" },
];
export const scopeLabel = (scope?: string) => SCOPE_OPTIONS.find((o) => o.value === scope)?.label ?? "";

export const MEASURE_OPTIONS: readonly SelectOption[] = [
  { value: "VALUE", label: "Sales in rupees" },
  { value: "QTY", label: "Packs sold" },
];

export const INCENTIVE_OPTIONS: readonly SelectOption[] = [
  { value: NONE, label: "No incentive" },
  { value: "PERCENT_ALL", label: "Percent of all sales, at the highest slab reached" },
  { value: "PERCENT_BAND", label: "Percent of the sales inside each slab" },
  { value: "FIXED", label: "Fixed amount, for the highest slab reached" },
];

const STATES: Record<string, { label: string; tint: Tint }> = {
  CURRENT: { label: "Running", tint: "green" },
  UPCOMING: { label: "Upcoming", tint: "blue" },
  ENDED: { label: "Ended", tint: "slate" },
};
export const stateBadge = (state?: string) => STATES[state ?? ""] ?? STATES.ENDED!;

/** "1500.00" as ₹1,500.00, or as packs without needless zeros. */
export function amountText(value: string | undefined, measure: SalesTarget["measure"]): string {
  return measure === "QTY" ? `${plain(value)} packs` : formatMoney(value);
}

/** Decimal text without the zeros at the end: "80.00" → "80". */
export const plain = (value: string | undefined) => (value?.includes(".") ? value.replace(/\.?0+$/, "") : (value ?? ""));

export const emptyTarget = (from: string, to: string): SalesTargetValues => ({
  scope: "SALESMAN", salesmanId: "", area: "", manufacturerId: "", itemId: "", branchId: "", measure: "VALUE", target: "", from, to, incentiveType: "", slabs: [], notes: "",
});

/** What a target is about can't change, so those fields only need to satisfy the form's rules. */
export const targetValues = (t: SalesTarget): SalesTargetValues => ({
  scope: t.scope ?? "SALESMAN",
  salesmanId: t.salesmanId ?? "",
  area: t.scope === "AREA" ? (t.name ?? "") : "",
  manufacturerId: t.scope === "COMPANY" ? (t.name ?? "") : "",
  itemId: t.scope === "PRODUCT" ? (t.name ?? "") : "",
  branchId: t.branchId ?? "",
  measure: t.measure ?? "VALUE",
  target: plain(t.target),
  from: t.from ?? "",
  to: t.to ?? "",
  incentiveType: t.incentiveType ?? "",
  slabs: (t.slabs ?? []).map((s) => ({ fromPercent: plain(s.fromPercent), reward: plain(s.reward) })),
  notes: t.notes ?? "",
});

export const updateBody = (v: SalesTargetValues): SalesTargetUpdateRequest => ({
  target: v.target,
  from: v.from,
  to: v.to,
  incentiveType: v.incentiveType || undefined,
  slabs: v.incentiveType ? v.slabs : [],
  notes: v.notes || undefined,
});

/** Only the subject of the chosen kind is sent, so a choice made before switching kind is dropped. */
export const createBody = (v: SalesTargetValues): SalesTargetCreateRequest => ({
  ...updateBody(v),
  scope: v.scope,
  measure: v.measure,
  salesmanId: v.salesmanId || undefined,
  area: v.scope === "AREA" ? v.area : undefined,
  manufacturerId: v.scope === "COMPANY" ? v.manufacturerId : undefined,
  itemId: v.scope === "PRODUCT" ? v.itemId : undefined,
  branchId: v.branchId || undefined,
});
