"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { isApiError, type ProfitRow, type RateDifferenceRow } from "@marunthagam/api-client";
import { Button, Callout, DataTable, DatePicker, Field, FilterBar, Pagination, ReportPage, Segmented, formatDate, formatMoney, type TableColumn } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { ExportButton } from "./ExportButton";

const PERMISSION = "reporting.profit.view";
const PAGE_SIZE = 25;
const VIEWS = [
  { value: "BILL", label: "Bills" },
  { value: "ITEM", label: "Medicines" },
  { value: "CATEGORY", label: "Categories" },
  { value: "RATES", label: "Rate differences" },
] as const;
type View = (typeof VIEWS)[number]["value"];

const amount = (v: string | null | undefined) => (v == null ? "—" : formatMoney(v));

function profitColumns(view: View): TableColumn<ProfitRow>[] {
  return [
    { key: "name", header: view === "BILL" ? "Bill" : view === "ITEM" ? "Medicine" : "Category", cell: (r) => r.label || "No category" },
    ...(view === "BILL" ? [{ key: "date", header: "Date", cell: (r: ProfitRow) => formatDate(r.date ?? "") }] : []),
    { key: "qty", header: "Quantity", numeric: true, cell: (r) => r.qty },
    { key: "sales", header: "Sales before GST", numeric: true, cell: (r) => amount(r.taxable) },
    { key: "cost", header: "Cost", numeric: true, cell: (r) => amount(r.cost) },
    { key: "margin", header: "Margin", numeric: true, cell: (r) => amount(r.margin) },
    { key: "pct", header: "Margin %", numeric: true, cell: (r) => (r.marginPct == null ? "—" : `${r.marginPct}%`) },
    { key: "uncosted", header: "Lines without cost", numeric: true, cell: (r) => r.uncostedLines },
  ];
}

const RATE_COLUMNS: TableColumn<RateDifferenceRow>[] = [
  { key: "item", header: "Medicine", cell: (r) => r.itemName },
  { key: "sold", header: "Sold", numeric: true, cell: (r) => r.soldQty },
  { key: "sell", header: "Sell rate", numeric: true, cell: (r) => amount(r.sellRate) },
  { key: "bought", header: "Bought", numeric: true, cell: (r) => r.boughtQty ?? "—" },
  { key: "buy", header: "Buy rate", numeric: true, cell: (r) => amount(r.buyRate) },
  { key: "diff", header: "Rate difference", numeric: true, cell: (r) => amount(r.rateDifference) },
  { key: "drift", header: "Buy rate change", numeric: true, cell: (r) => amount(r.buyRateDrift) },
  { key: "qtyDiff", header: "Quantity difference", numeric: true, cell: (r) => r.qtyDifference ?? "—" },
];

/**
 * Profit report (/reports/profit, RPT-06, ANX-01): margin on landed cost by bill, medicine or category, and buy / sell
 * rate and quantity differences. A line with no known cost is counted apart, never as profit. Read-only.
 */
export function ProfitReportScreen() {
  const permissions = usePermissions();
  const [view, setView] = useState<View>("ITEM");
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const rangeBad = Boolean(from && to && from > to);
  useEffect(() => setPage(0), [view, from, to]);

  const range = { from: from || undefined, to: to || undefined };
  const profit = useQuery({
    queryKey: keys.reports.profit(view, range, page),
    queryFn: () => api.get("/api/v1/reports/profit", { query: { by: view === "RATES" ? "ITEM" : view, ...range, page, size: PAGE_SIZE } }),
    enabled: view !== "RATES" && !rangeBad,
    placeholderData: keepPreviousData,
  });
  const rates = useQuery({
    queryKey: keys.reports.profit("RATES", range, page),
    queryFn: () => api.get("/api/v1/reports/profit/rates", { query: { ...range, page, size: PAGE_SIZE } }),
    enabled: view === "RATES" && !rangeBad,
    placeholderData: keepPreviousData,
  });
  const query = view === "RATES" ? rates : profit;

  const header = { eyebrow: "Reports", title: "Profit report" } as const;
  if ((!permissions.isPending && !permissions.isError && !permissions.has(PERMISSION)) || (query.isError && isApiError(query.error) && query.error.status === 403)) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see the profit report. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  const shared = { loading: !rangeBad && query.isPending, emptyTitle: from || to ? "Nothing was sold in this period." : "Nothing has been sold yet.", "data-testid": "profit-report" };
  const exportRequest =
    view === "RATES"
      ? { path: "/api/v1/reports/profit/rates/export" as const, query: range }
      : { path: "/api/v1/reports/profit/export" as const, query: { by: view, ...range } };

  return (
    <ReportPage
      {...header}
      description="Margin on landed cost, from posted bills. Lines with no known cost are left out of the margin."
      actions={<ExportButton permission="reporting.profit.export" disabled={rangeBad} request={{ ...exportRequest, fallbackName: "profit-report.csv" }} data-testid="profit-report-export" />}
      filters={
        <div className="flex flex-col gap-3">
          <Segmented value={view} onValueChange={(v) => setView(v as View)} options={VIEWS} aria-label="Group by" />
          <FilterBar onClear={() => { setFrom(""); setTo(""); }} canClear={Boolean(from || to)}>
            <Field label="From" error={rangeBad ? "From must be on or before To." : undefined}>
              <DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Any date" />
            </Field>
            <Field label="To">
              <DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Any date" />
            </Field>
          </FilterBar>
        </div>
      }
      footer={<Pagination page={page} size={PAGE_SIZE} totalItems={rangeBad ? 0 : (query.data?.totalItems ?? 0)} totalPages={rangeBad ? 0 : (query.data?.totalPages ?? 0)} onPageChange={setPage} busy={query.isFetching} noun="rows" />}
    >
      {query.isError && !rangeBad ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void query.refetch()} data-testid="profit-report-retry">Try again</Button>}>
          {problemMessage(query.error, "Couldn't load the profit report.")}
        </Callout>
      ) : view === "RATES" ? (
        <DataTable label="Rate and quantity differences" rows={rates.data?.items ?? []} getKey={(r) => r.itemId ?? ""} columns={RATE_COLUMNS} {...shared} />
      ) : (
        <DataTable label="Profit" rows={profit.data?.items ?? []} getKey={(r) => r.key ?? ""} columns={profitColumns(view)} {...shared} />
      )}
    </ReportPage>
  );
}
