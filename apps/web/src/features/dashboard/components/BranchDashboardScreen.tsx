"use client";

import { useState } from "react";
import { isApiError, type BranchFigures } from "@meno/api-client";
import { Callout, DataList, DatePicker, Field, FilterBar, PageHeader, Segmented, formatCount, formatDate, formatMoney, type DataColumn } from "@meno/ui";
import { branchPeriodFor } from "@meno/validation";
import { ExportButton } from "@/features/reports/components/ExportButton";
import { NoteReportOpened } from "@/features/reportsCentre/components/NoteReportOpened";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useBranchDashboard } from "../queries";
import { BRANCH_METRICS, branchMetric, rankBranches, type BranchMetric } from "../branches";
import { DashboardError } from "./DashboardError";
import { DashboardSkeleton } from "./DashboardSkeleton";
import { KpiGrid } from "./KpiGrid";
import { KpiTile } from "./KpiTile";
import { TopList } from "./TopList";

const VIEW = "reporting.branch.view";
const EXPORT = "reporting.branch.export";

/**
 * Branch dashboard (/dashboard/branches, DSH-06, RPT-10, MKT-10): the branches side by side and one consolidated total,
 * from GET /api/v1/dashboard/branches. Money is the server's decimal text; nothing is added up here. Needs
 * reporting.branch.view; the API checks it and shows only the branches the person works at.
 */
export function BranchDashboardScreen() {
  const permissions = usePermissions();
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [metric, setMetric] = useState<BranchMetric>("sales");
  const [maxRangeDays, setMaxRangeDays] = useState<number | undefined>(undefined);
  const check = branchPeriodFor({ maxRangeDays }).safeParse({ from, to });
  const dateError = check.success ? undefined : check.error.issues[0]?.message;
  const dashboard = useBranchDashboard(dateError ? "" : from, dateError ? "" : to);
  const data = dashboard.data;
  if (data?.maxRangeDays && data.maxRangeDays !== maxRangeDays) setMaxRangeDays(data.maxRangeDays);

  const denied = (!permissions.isPending && !permissions.isError && !permissions.has(VIEW)) || (dashboard.isError && isApiError(dashboard.error) && dashboard.error.status === 403);
  const header = (
    <PageHeader
      eyebrow="Dashboard"
      title="Branch dashboard"
      description="Your branches side by side: sales, margin, stock and expiry."
      className="mb-0"
      actions={denied ? undefined : <ExportButton permission={EXPORT} request={{ path: "/api/v1/reports/branches/export", query: { from: from || undefined, to: to || undefined }, fallbackName: "branch-comparison.csv" }} disabled={Boolean(dateError)} />}
    />
  );

  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to compare branches. Ask the business owner if you need it.</Callout>
      </div>
    );
  }

  const filters = (
    <FilterBar data-testid="branch-filters">
      <Field label="From" error={dateError}>
        <DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Start of month" />
      </Field>
      <Field label="To">
        <DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Today" />
      </Field>
    </FilterBar>
  );

  if (dashboard.isError) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        {filters}
        <DashboardError message={problemMessage(dashboard.error, "Couldn’t load the branch dashboard.")} onRetry={() => void dashboard.refetch()} />
      </div>
    );
  }
  if (!data) {
    return (
      <div className="flex flex-col gap-4" aria-busy="true" aria-label="Loading">
        {header}
        <DashboardSkeleton tiles={4} />
      </div>
    );
  }

  const rows = data.branches ?? [];
  const total = data.total;
  const chosen = branchMetric(metric);
  return (
    <div className="flex flex-col gap-6" data-testid="branch-dashboard">
      <NoteReportOpened code="BRANCH_COMPARISON" />
      {header}
      {filters}
      <Callout tone="info">
        {formatDate(data.from)} to {formatDate(data.to)}. Sales are from saved bills, before returns. Margin is the value before GST less the cost of the batches sold. Stock and expiry are as of now; near expiry means within {data.nearExpiryDays} days.
      </Callout>
      <KpiGrid>
        <KpiTile id="total-sales" title="Sales, all branches" value={formatMoney(total?.sales)} />
        <KpiTile id="total-margin" title="Margin, all branches" value={total?.margin != null ? formatMoney(total.margin) : null} reason="No bill in this period has a known stock cost." />
        <KpiTile id="total-stock" title="Stock value, all branches" value={formatMoney(total?.stockValue)} />
        <KpiTile id="total-expired" title="Expired stock value" value={formatMoney(total?.expiredValue)} />
      </KpiGrid>
      {(total?.uncostedBills ?? 0) > 0 && (
        <Callout tone="warning">
          {formatCount(total?.uncostedBills ?? 0)} {total?.uncostedBills === 1 ? "bill has" : "bills have"} no known stock cost, so {total?.uncostedBills === 1 ? "it is" : "they are"} left out of margin.
        </Callout>
      )}
      <div className="flex flex-col gap-2">
        <Segmented aria-label="Compare branches by" value={metric} onValueChange={(v) => setMetric(v as BranchMetric)} options={BRANCH_METRICS.map((m) => ({ value: m.value, label: m.label }))} />
        <TopList
          id="branch-ranking"
          title={`Branches by ${chosen.label.toLowerCase()}`}
          emptyTitle="No branches to compare."
          rows={rankBranches(rows, metric).map((r) => ({ key: r.branchId ?? "", label: r.name ?? "", note: chosen.note(r), value: chosen.read(r) == null ? "Not known" : formatMoney(chosen.read(r)) }))}
        />
      </div>
      <section aria-label="Branch comparison" className="flex flex-col gap-2">
        <h2 className="text-[13px] font-medium text-ink">Branch comparison</h2>
        <DataList items={rows} getKey={(r) => r.branchId ?? ""} columns={COLUMNS} stacked={stacked} emptyTitle="No branches to compare." data-testid="branch-table" />
      </section>
    </div>
  );
}

const money = (v: string | null | undefined) => (v == null ? "Not known" : formatMoney(v));

const COLUMNS: DataColumn<BranchFigures>[] = [
  { id: "name", header: "Branch", track: "minmax(0,1.4fr)", className: "text-[13.5px] font-medium text-ink", cell: (r) => r.name },
  { id: "bills", header: "Bills", track: "70px", className: "text-right tabular-nums text-ink-2", cell: (r) => formatCount(r.bills ?? 0) },
  { id: "sales", header: "Sales", track: "130px", className: "text-right tabular-nums text-ink", cell: (r) => formatMoney(r.sales) },
  { id: "share", header: "Share", track: "70px", className: "text-right tabular-nums text-ink-2", cell: (r) => `${r.salesSharePct}%` },
  { id: "margin", header: "Margin", track: "150px", className: "text-right tabular-nums text-ink", cell: (r) => (r.margin == null ? "Not known" : `${formatMoney(r.margin)} (${r.marginPct}%)`) },
  { id: "stock", header: "Stock value", track: "130px", className: "text-right tabular-nums text-ink-2", cell: (r) => formatMoney(r.stockValue) },
  { id: "near", header: "Near expiry", track: "130px", className: "text-right tabular-nums text-ink-2", cell: (r) => formatMoney(r.nearExpiryValue) },
  { id: "expired", header: "Expired", track: "130px", className: "text-right tabular-nums text-ink-2", cell: (r) => formatMoney(r.expiredValue) },
];

function stacked(r: BranchFigures) {
  return (
    <>
      <span className="flex items-center justify-between gap-2">
        <span className="min-w-0 truncate text-[13.5px] font-medium text-ink">{r.name}</span>
        <span className="tabular-nums text-ink">{formatMoney(r.sales)}</span>
      </span>
      <span className="text-[12px] text-ink-3">
        Margin {money(r.margin)} · Stock {formatMoney(r.stockValue)} · Near expiry {formatMoney(r.nearExpiryValue)} · Expired {formatMoney(r.expiredValue)}
      </span>
    </>
  );
}
