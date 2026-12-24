import type { HomeInsight, HomeWidget } from "@marunthagam/api-client";
import { formatMoney } from "@marunthagam/ui";

const pct = (value: string | undefined) => `${(value ?? "0").replace(/^-/, "")}%`;

/**
 * The plain-language sentence of a highlight (ANX-05). The API sends what happened as numbers (`code` + `params`); the
 * words and the money format are written here so they follow the app's format, not the server's.
 */
export function insightText(i: HomeInsight): string {
  const p = i.params ?? {};
  const down = Number(p.changePct) < 0;
  switch (i.code) {
    case "SALES_TREND":
      return `Sales this month are ${down ? "down" : "up"} ${pct(p.changePct)} against the same days last month (${formatMoney(p.now)} now, ${formatMoney(p.before)} then).`;
    case "ITEM_TREND":
      return `Sales of ${p.item} are ${down ? "down" : "up"} ${pct(p.changePct)} against the same days last month.`;
    case "NEAR_EXPIRY":
      return `${p.count} ${p.count === "1" ? "batch expires" : "batches expire"} within ${p.days} days, worth ${formatMoney(p.value)} at cost.`;
    case "LOW_STOCK":
      return `${p.count} ${p.count === "1" ? "medicine is" : "medicines are"} at or below the reorder level.`;
    default:
      return i.code ?? "";
  }
}

/** A widget's figure as shown: money with its grouping, a count as is. Null when the widget has no figure. */
export function widgetValue(w: HomeWidget): string | null {
  if (w.status !== "READY" || w.value == null) return null;
  return w.kind === "MONEY" ? formatMoney(w.value) : w.value;
}

/** The six figures at the top of the home page, in the order the demo shows them. Layout only: the API decides who gets which. */
const HEADLINE = ["TODAY_SALES", "TODAY_PURCHASES", "GROSS_MARGIN", "CASH_COLLECTION", "RECEIVABLES", "PAYABLES"];

/** Splits the widgets into the top strip, the other figures and the lists. Whatever the API sent is always in one of them. */
export function arrangeWidgets(widgets: readonly HomeWidget[]): { headline: HomeWidget[]; more: HomeWidget[]; lists: HomeWidget[] } {
  const rank = (w: HomeWidget) => HEADLINE.indexOf(w.code ?? "");
  const figures = widgets.filter((w) => w.kind !== "LIST");
  const headline = figures.filter((w) => rank(w) >= 0).sort((a, b) => rank(a) - rank(b));
  const more = figures.filter((w) => rank(w) < 0);
  // Someone with none of the six (a stock keeper) gets their own figures at the top instead.
  return { headline: headline.length ? headline : more, more: headline.length ? more : [], lists: widgets.filter((w) => w.kind === "LIST") };
}

/** Where to move a person who opens /dashboard: their landing route, once per sign-in (so the Dashboard menu item still works). */
export function redirectTarget(landing: string | undefined, alreadyLanded: boolean): string | null {
  if (!landing || alreadyLanded) return null;
  const to = landing.endsWith("/") ? landing : `${landing}/`;
  return to === "/dashboard/" ? null : to;
}
