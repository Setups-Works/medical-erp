import type { Tint } from "@meno/ui";
import type { SchemeState, SchemeUse } from "./queries";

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
