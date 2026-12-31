"use client";

import { useSearchParams } from "next/navigation";
import { useState } from "react";
import { isApiError, type BranchFigures } from "@marunthagam/api-client";
import { Button, Callout, DataTable, DatePicker, Field, FilterBar, ReportPage, formatCount, formatDate, formatMoney, type TableColumn } from "@marunthagam/ui";
import { branchPeriodFor } from "@marunthagam/validation";
import { useBranchDashboard } from "@/features/dashboard/queries";
import { NoteReportOpened } from "@/features/reportsCentre/components/NoteReportOpened";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { ExportButton } from "./ExportButton";

const PERMISSION = "reporting.branch.view";
const EXPORT_PERMISSION = "reporting.branch.export";

const known = (v: string | null | undefined, text: (v: string) => string) => (v == null ? "Not known" : text(v));

const COLUMNS: TableColumn<BranchFigures>[] = [
  { key: "branch", header: "Branch", cell: (r) => <span className={r.branchId ? "" : "font-medium"}>{r.name}</span> },
  { key: "bills", header: "Bills", numeric: true, cell: (r) => formatCount(r.bills ?? 0) },
  { key: "sales", header: "Sales", numeric: true, cell: (r) => formatMoney(r.sales) },
  { key: "share", header: "Share of sales", numeric: true, cell: (r) => `${r.salesSharePct}%` },
  { key: "margin", header: "Margin", numeric: true, cell: (r) => known(r.margin, (v) => formatMoney(v)) },
  { key: "marginPct", header: "Margin %", numeric: true, cell: (r) => known(r.marginPct, (v) => `${v}%`) },
  { key: "uncosted", header: "Bills without cost", numeric: true, cell: (r) => formatCount(r.uncostedBills ?? 0) },
  { key: "stock", header: "Stock value", numeric: true, cell: (r) => formatMoney(r.stockValue) },
  { key: "near", header: "Near expiry", numeric: true, cell: (r) => `${formatMoney(r.nearExpiryValue)} (${formatCount(r.nearExpiryBatches ?? 0)})` },
  { key: "expired", header: "Expired", numeric: true, cell: (r) => `${formatMoney(r.expiredValue)} (${formatCount(r.expiredBatches ?? 0)})` },
];

/**
 * Branch comparison report (/reports/branches?from=&to=, RPT-10): every figure of each branch in one table with an
 * "All branches" row, and the CSV. The same read as the Branch dashboard (GET /api/v1/dashboard/branches). Needs
 * reporting.branch.view; the API checks it and lists only the branches the person works at.
 */
export function BranchComparisonScreen() {
  const permissions = usePermissions();
  const params = useSearchParams();
  const [from, setFrom] = useState(params.get("from") ?? "");
  const [to, setTo] = useState(params.get("to") ?? "");
  const [maxRangeDays, setMaxRangeDays] = useState<number | undefined>(undefined);
  const check = branchPeriodFor({ maxRangeDays }).safeParse({ from, to });
  const dateError = check.success ? undefined : check.error.issues[0]?.message;
  const query = useBranchDashboard(dateError ? "" : from, dateError ? "" : to);
  const data = query.data;
  if (data?.maxRangeDays && data.maxRangeDays !== maxRangeDays) setMaxRangeDays(data.maxRangeDays);
  const denied = (!permissions.isPending && !permissions.isError && !permissions.has(PERMISSION)) || (query.isError && isApiError(query.error) && query.error.status === 403);

  const header = { eyebrow: "Reports", title: "Branch comparison" } as const;
  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to compare branches. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  const branches = data?.branches ?? [];
  const rows = dateError || branches.length === 0 ? [] : [...branches, ...(data?.total ? [data.total] : [])];
  const period = data && !dateError ? ` ${formatDate(data.from)} to ${formatDate(data.to)}.` : "";

  return (
    <ReportPage
      {...header}
      description={`Each branch side by side: sales before returns, margin over bills with a known cost, and stock and expiry as of now.${period}`}
      actions={<ExportButton permission={EXPORT_PERMISSION} disabled={Boolean(dateError)} request={{ path: "/api/v1/reports/branches/export", query: { from: from || undefined, to: to || undefined }, fallbackName: "branch-comparison.csv" }} data-testid="branch-report-export" />}
      filters={
        <FilterBar
          onClear={() => {
            setFrom("");
            setTo("");
          }}
          canClear={Boolean(from || to)}
          data-testid="branch-report-filters"
        >
          <Field label="From" error={dateError}>
            <DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Start of month" />
          </Field>
          <Field label="To">
            <DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Today" />
          </Field>
        </FilterBar>
      }
    >
      <NoteReportOpened code="BRANCH_COMPARISON" />
      {query.isError && !dateError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void query.refetch()} data-testid="branch-report-retry">Try again</Button>}>
          {problemMessage(query.error, "Couldn't load the branch comparison.")}
        </Callout>
      ) : (
        <DataTable label="Branch comparison" rows={rows} getKey={(r) => r.branchId ?? "total"} columns={COLUMNS} loading={!dateError && query.isPending} emptyTitle="No branches to compare." data-testid="branch-report" />
      )}
    </ReportPage>
  );
}
