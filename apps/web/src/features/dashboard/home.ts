import type { HomeInsight, HomeWidget } from "@meno/api-client";
import { formatMoney } from "@meno/ui";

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

/** Widgets grouped under their group label, in the order the API sent them. */
export function groupWidgets(widgets: readonly HomeWidget[]): { group: string; widgets: HomeWidget[] }[] {
  const out: { group: string; widgets: HomeWidget[] }[] = [];
  for (const w of widgets) {
    const name = w.group ?? "";
    const g = out.find((x) => x.group === name);
    if (g) g.widgets.push(w);
    else out.push({ group: name, widgets: [w] });
  }
  return out;
}

/** Where to move a person who opens /dashboard: their landing route, once per sign-in (so the Dashboard menu item still works). */
export function redirectTarget(landing: string | undefined, alreadyLanded: boolean): string | null {
  if (!landing || alreadyLanded) return null;
  const to = landing.endsWith("/") ? landing : `${landing}/`;
  return to === "/dashboard/" ? null : to;
}
