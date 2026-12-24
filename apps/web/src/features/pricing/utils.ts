import type { Tint } from "@marunthagam/ui";
import type { SchemeState, SchemeUse, TradeKind } from "./queries";

export const SCHEME_VIEW = "pricing.scheme.view";
export const SCHEME_MANAGE = "pricing.scheme.manage";
export const ANY = "ANY";

/** Words for the closed list of uses (DATA_MODEL.md, ck_free_qty_scheme_applies_to). */
const USE_WORDS: Record<SchemeUse, string> = { SALE: "Sales", PURCHASE: "Purchases", BOTH: "Sales and purchases" };
export const USE_OPTIONS = (Object.keys(USE_WORDS) as SchemeUse[]).map((value) => ({ value, label: USE_WORDS[value] }));
export const USE_FILTER_OPTIONS = [{ value: ANY, label: "Any use" }, ...USE_OPTIONS];

const STATE_WORDS: Record<SchemeState, { label: string; tint: Tint }> = {
  CURRENT: { label: "Running", tint: "green" },
  UPCOMING: { label: "Upcoming", tint: "blue" },
  ENDED: { label: "Ended", tint: "slate" },
  OFF: { label: "Off", tint: "slate" },
};
export const STATE_FILTER_OPTIONS = [
  { value: ANY, label: "All" },
  ...(Object.keys(STATE_WORDS) as SchemeState[]).map((value) => ({ value, label: STATE_WORDS[value].label })),
];

export function schemeUseLabel(use: string | null | undefined): string {
  return USE_WORDS[use as SchemeUse] ?? "Unknown";
}

export function stateBadge(state: string | null | undefined): { label: string; tint: Tint } {
  return STATE_WORDS[state as SchemeState] ?? { label: "Unknown", tint: "slate" };
}

export function parseUse(raw: string | null | undefined): SchemeUse | undefined {
  return raw === "SALE" || raw === "PURCHASE" || raw === "BOTH" ? raw : undefined;
}

export function parseState(raw: string | null | undefined): SchemeState | undefined {
  return raw === "CURRENT" || raw === "UPCOMING" || raw === "ENDED" || raw === "OFF" ? raw : undefined;
}

/** "10.000" -> "10", "0.500" -> "0.5": text work only, no arithmetic. */
export function qtyText(qty: string | null | undefined): string {
  if (!qty) return "";
  if (!qty.includes(".")) return qty;
  // A loop, not /0+$/: that regex backtracks badly on long runs of zeros (CodeQL js/polynomial-redos).
  let end = qty.length;
  while (end > 0 && qty[end - 1] === "0") end--;
  if (end > 0 && qty[end - 1] === ".") end--;
  return qty.slice(0, end);
}

/** "Buy 10, get 1 free". */
export function schemeText(buyQty: string | null | undefined, freeQty: string | null | undefined): string {
  return `Buy ${qtyText(buyQty)}, get ${qtyText(freeQty)} free`;
}

// ---------------------------------------------------------------- trade schemes (PRC-05 / PRC-10 / WHS-08)


/** Words for the closed list of kinds (DATA_MODEL.md, ck_trade_scheme_kind). */
const KIND_WORDS: Record<TradeKind, { label: string; help: string }> = {
  ITEM_PERCENT: { label: "Scheme % on a medicine", help: "A percentage off one medicine's line." },
  VALUE_PERCENT: { label: "Spend and get % off", help: "Spend at least an amount and get a percentage off." },
  VALUE_FREE_GOODS: { label: "Spend and get free goods", help: "Spend at least an amount and get a medicine free, once per bill." },
};
export const KIND_OPTIONS = (Object.keys(KIND_WORDS) as TradeKind[]).map((value) => ({ value, label: KIND_WORDS[value].label }));
export const KIND_FILTER_OPTIONS = [{ value: ANY, label: "Any kind" }, ...KIND_OPTIONS];

export function kindLabel(kind: string | null | undefined): string {
  return KIND_WORDS[kind as TradeKind]?.label ?? "Unknown";
}

export function kindHelp(kind: string | null | undefined): string {
  return KIND_WORDS[kind as TradeKind]?.help ?? "";
}

export function parseKind(raw: string | null | undefined): TradeKind | undefined {
  return raw === "ITEM_PERCENT" || raw === "VALUE_PERCENT" || raw === "VALUE_FREE_GOODS" ? raw : undefined;
}

/** "5.00" -> "5", "12.50" -> "12.5": text work only, no arithmetic. */
export function pctText(pct: string | null | undefined): string {
  return qtyText(pct);
}

/** The benefit in words: "5% off", "4% off on ₹10,000.00 or more", "2 free on ₹5,000.00 or more". Amount text comes formatted. */
export function benefitText(s: { kind?: string; discountPct?: string; minSpend?: string; freeQty?: string; freeItemName?: string }, money: (v: string | undefined) => string): string {
  if (s.kind === "ITEM_PERCENT") return `${pctText(s.discountPct)}% off`;
  const when = `on ${money(s.minSpend)} or more`;
  if (s.kind === "VALUE_PERCENT") return `${pctText(s.discountPct)}% off ${when}`;
  return `${qtyText(s.freeQty)} × ${s.freeItemName ?? "medicine"} free ${when}`;
}
