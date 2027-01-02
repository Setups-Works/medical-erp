import type { HomeKpi } from "@marunthagam/api-client";
import { formatMoney } from "@marunthagam/ui";
import { changeText } from "@marunthagam/ui/figures";

export const PERIODS = [
  { value: "TODAY", label: "Today", versus: "vs yesterday" },
  { value: "YESTERDAY", label: "Yesterday", versus: "vs the day before" },
  { value: "DAYS_7", label: "7 days", versus: "vs the 7 days before" },
  { value: "DAYS_30", label: "30 days", versus: "vs the 30 days before" },
  { value: "FY", label: "Financial year", versus: "vs the same length before" },
] as const;

const TITLES: Record<string, { title: string; href: string }> = {
  SALES: { title: "Sales", href: "/sales/invoices/" },
  PURCHASES: { title: "Purchases", href: "/purchase/invoices/" },
  MARGIN_PCT: { title: "Gross margin", href: "/reports/profit/" },
  COLLECTED: { title: "Cash collected", href: "/dashboard/finance/" },
  RECEIVABLES: { title: "Receivables", href: "/reports/outstanding/" },
  PAYABLES: { title: "Payables", href: "/purchase/invoices/" },
};

export type KpiView = { id: string; title: string; href: string; value: string | null; change?: { text: string; tone: "ok" | "crit" | "muted" } };

/** One cell of the strip. The values and the change are the server's decimal text; only their sign is read here. */
export function kpiView(kpi: HomeKpi, versus: string): KpiView {
  const key = kpi.key ?? "";
  const meta = TITLES[key] ?? { title: key, href: "/dashboard/" };
  const percent = key === "MARGIN_PCT";
  const value = kpi.value == null ? null : percent ? `${kpi.value}%` : formatMoney(kpi.value);
  const change = changeText(kpi.change, versus, percent ? " pts" : "%");
  return { id: key, ...meta, value, change };
}
