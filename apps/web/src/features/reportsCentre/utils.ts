import type { ReportCentreFilter, ReportCentreReport } from "@marunthagam/api-client";
import { formatDate } from "@marunthagam/ui";

/** Reports grouped by their catalogue group, groups and reports in catalogue order. */
export function groupReports(reports: readonly ReportCentreReport[]): { group: string; reports: ReportCentreReport[] }[] {
  const out: { group: string; reports: ReportCentreReport[] }[] = [];
  for (const r of reports) {
    const group = r.group ?? "";
    const bucket = out.find((g) => g.group === group);
    if (bucket) bucket.reports.push(r);
    else out.push({ group, reports: [r] });
  }
  return out;
}

/** A report's address as the static site serves it, with the closing slash; without it the page reloads in full. */
export const reportHref = (route: string | undefined): string => `${(route ?? "/reports").replace(/\/$/, "")}/`;

/** Where a saved filter opens: the report's route with the filter in the address (from, to, q), which the report reads. */
export function filterHref(route: string, f: Pick<ReportCentreFilter, "from" | "to" | "search">): string {
  const p = new URLSearchParams();
  if (f.from) p.set("from", f.from);
  if (f.to) p.set("to", f.to);
  if (f.search) p.set("q", f.search);
  const q = p.toString();
  return q ? `${reportHref(route)}?${q}` : reportHref(route);
}

/** "01 Oct 2026 to 31 Dec 2026" / "from 01 Oct 2026" / "until 31 Dec 2026", then the search in quotes. */
export function filterSummary(f: Pick<ReportCentreFilter, "from" | "to" | "search">): string {
  const parts: string[] = [];
  if (f.from && f.to) parts.push(`${formatDate(f.from)} to ${formatDate(f.to)}`);
  else if (f.from) parts.push(`from ${formatDate(f.from)}`);
  else if (f.to) parts.push(`until ${formatDate(f.to)}`);
  if (f.search) parts.push(`“${f.search}”`);
  return parts.join(" · ");
}

/** The search / date values a report screen starts with when opened from a saved filter. Blank when none. */
export function startingFilter(params: { get(name: string): string | null }): { from: string; to: string; q: string } {
  const date = (v: string | null) => (v && /^\d{4}-\d{2}-\d{2}$/.test(v) ? v : "");
  return { from: date(params.get("from")), to: date(params.get("to")), q: (params.get("q") ?? "").slice(0, 100) };
}
