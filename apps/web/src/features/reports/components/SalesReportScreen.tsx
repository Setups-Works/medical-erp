"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { isApiError, type SalesRegisterBillRow, type SalesRegisterGroupRow, type SalesRegisterShiftRow, type SalesReturnRegisterRow, type SalesTrendRow } from "@marunthagam/api-client";
import { Button, Callout, DataTable, DatePicker, Field, FilterBar, Icon, Input, Pagination, ReportPage, Segmented, formatDate, formatInstantInZone, formatMoney, type TableColumn } from "@marunthagam/ui";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { SALES_REGISTER_PAGE_SIZE, useSalesBills, useSalesGroups, useSalesReturns, useSalesShifts, useSalesTrend, type SalesGrouping } from "../salesRegisterQueries";
import { ExportButton } from "./ExportButton";

const PERMISSION = "reporting.salesregister.view";
const EXPORT_PERMISSION = "reporting.salesregister.export";

const VIEWS = [
  { value: "DAY", label: "Day" },
  { value: "MONTH", label: "Month" },
  { value: "BILLS", label: "Bills" },
  { value: "CUSTOMER", label: "Customers" },
  { value: "DOCTOR", label: "Doctors" },
  { value: "USER", label: "Users" },
  { value: "BRANCH", label: "Branches" },
  { value: "SHIFTS", label: "POS shifts" },
  { value: "RETURNS", label: "Sales returns" },
  { value: "TRENDS", label: "Trends" },
] as const;
type View = (typeof VIEWS)[number]["value"];

const NONE_LABEL: Partial<Record<SalesGrouping, string>> = { CUSTOMER: "Walk-in (no name)", DOCTOR: "No doctor recorded", USER: "Not recorded" };

const money = <T,>(key: string, header: string, value: (r: T) => string): TableColumn<T> => ({ key, header, numeric: true, cell: (r) => formatMoney(value(r)) });
const time = (iso: string) => formatInstantInZone(iso, "Asia/Kolkata");

function groupColumns(by: SalesGrouping): TableColumn<SalesRegisterGroupRow>[] {
  const header = VIEWS.find((v) => v.value === by)?.label.replace(/e?s$/, "") ?? "Group";
  return [
    { key: "group", header: by === "BRANCH" ? "Branch" : header, cell: (r) => (by === "DAY" ? formatDate(r.label ?? "") : r.label || NONE_LABEL[by]) },
    { key: "bills", header: "Bills", numeric: true, cell: (r) => r.bills },
    money("taxable", "Taxable", (r) => r.taxable ?? "0"),
    money("tax", "Tax", (r) => r.tax ?? "0"),
    money("total", "Total", (r) => r.total ?? "0"),
  ];
}

const BILL_COLUMNS: TableColumn<SalesRegisterBillRow>[] = [
  { key: "doc", header: "Bill", cell: (r) => <span className="font-mono">{r.docNo}</span> },
  { key: "date", header: "Date", cell: (r) => formatDate(r.docDate ?? "") },
  { key: "customer", header: "Customer", cell: (r) => r.customerName ?? "Walk-in" },
  { key: "doctor", header: "Doctor", cell: (r) => r.doctorName ?? "" },
  { key: "user", header: "User", cell: (r) => r.userName ?? "" },
  { key: "mode", header: "Payment", cell: (r) => r.paymentMode ?? "" },
  money("tax", "Tax", (r) => r.tax ?? "0"),
  money("total", "Total", (r) => r.total ?? "0"),
];

const SHIFT_COLUMNS: TableColumn<SalesRegisterShiftRow>[] = [
  { key: "branch", header: "Branch", cell: (r) => r.branchName },
  { key: "cashier", header: "Cashier", cell: (r) => r.cashierName ?? "" },
  { key: "opened", header: "Opened", cell: (r) => (r.openedAt ? time(r.openedAt) : "") },
  { key: "closed", header: "Closed", cell: (r) => (r.closedAt ? time(r.closedAt) : "Still open") },
  { key: "bills", header: "Bills", numeric: true, cell: (r) => r.bills },
  money("total", "Sales", (r) => r.total ?? "0"),
];

const RETURN_COLUMNS: TableColumn<SalesReturnRegisterRow>[] = [
  { key: "no", header: "Credit note", cell: (r) => <span className="font-mono">{r.noteNo}</span> },
  { key: "date", header: "Date", cell: (r) => formatDate(r.noteDate ?? "") },
  { key: "branch", header: "Branch", cell: (r) => r.branchName ?? "" },
  { key: "customer", header: "Customer", cell: (r) => r.customerName ?? "Walk-in" },
  money("taxable", "Taxable", (r) => r.taxable ?? "0"),
  money("tax", "Tax", (r) => r.tax ?? "0"),
  money("total", "Total", (r) => r.total ?? "0"),
];

const TREND_COLUMNS: TableColumn<SalesTrendRow>[] = [
  { key: "month", header: "Month", cell: (r) => r.month },
  money("sales", "Sales", (r) => r.sales ?? "0"),
  money("collected", "Money collected", (r) => r.collected ?? "0"),
  money("purchases", "Purchases", (r) => r.purchases ?? "0"),
];

/** Bar widths only: rounded ratios for drawing, never shown as figures. */
function TrendChart({ rows, other, label }: { rows: SalesTrendRow[]; other: "collected" | "purchases"; label: string }) {
  const max = Math.max(1, ...rows.flatMap((r) => [Number(r.sales), Number(r[other])]));
  return (
    <figure className="flex flex-col gap-2" aria-label={`Sales and ${label.toLowerCase()} by month`}>
      <figcaption className="text-[13px] font-medium text-ink">Sales (dark) and {label.toLowerCase()} (light)</figcaption>
      {rows.map((r) => (
        <div key={r.month} className="grid grid-cols-[64px_1fr] items-center gap-2 text-[12px] text-ink-3">
          <span>{r.month}</span>
          <span className="flex flex-col gap-0.5" aria-hidden>
            <span className="h-2 rounded-tab bg-ink" style={{ width: `${(Number(r.sales) / max) * 100}%` }} />
            <span className="h-2 rounded-tab bg-ink-3 opacity-50" style={{ width: `${(Number(r[other]) / max) * 100}%` }} />
          </span>
        </div>
      ))}
    </figure>
  );
}

/**
 * Sales report (/reports/sales, RPT-02, ANX-06, ANX-07): the sales register by day, month, bill, customer, doctor, user
 * and branch, the POS shift and sales-return registers, and monthly trends. Posted documents only. Read-only; needs
 * reporting.salesregister.view and the API checks every call.
 */
export function SalesReportScreen() {
  const permissions = usePermissions();
  const [view, setView] = useState<View>("DAY");
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const rangeBad = Boolean(from && to && from > to);
  useEffect(() => setPage(0), [view, q, from, to]);

  const range = { from: from || undefined, to: to || undefined };
  const filter = { q, ...range };
  const grouping: SalesGrouping = view === "BILLS" || view === "SHIFTS" || view === "RETURNS" || view === "TRENDS" ? "DAY" : view;
  const isGroup = grouping === view;
  const groups = useSalesGroups(grouping, filter, page, isGroup && !rangeBad);
  const bills = useSalesBills(filter, page, view === "BILLS" && !rangeBad);
  const shifts = useSalesShifts(range, page, view === "SHIFTS" && !rangeBad);
  const returns = useSalesReturns(filter, page, view === "RETURNS" && !rangeBad);
  const trend = useSalesTrend(view === "TRENDS");
  const query = view === "BILLS" ? bills : view === "SHIFTS" ? shifts : view === "RETURNS" ? returns : view === "TRENDS" ? trend : groups;
  const paged = view === "BILLS" ? bills.data : view === "SHIFTS" ? shifts.data : view === "RETURNS" ? returns.data : view === "TRENDS" ? undefined : groups.data;

  const header = { eyebrow: "Reports", title: "Sales report" } as const;
  const denied = (!permissions.isPending && !permissions.isError && !permissions.has(PERMISSION)) || (query.isError && isApiError(query.error) && query.error.status === 403);
  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see the sales report. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  const searchable = view !== "SHIFTS" && view !== "TRENDS";
  const tooShort = searchable && search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  const exportRequest =
    view === "BILLS" ? { path: "/api/v1/reports/sales/export/bills" as const, query: filter }
    : view === "SHIFTS" ? { path: "/api/v1/reports/sales/export/shifts" as const, query: range }
    : view === "RETURNS" ? { path: "/api/v1/reports/sales/export/returns" as const, query: filter }
    : { path: "/api/v1/reports/sales/export/register" as const, query: { by: grouping, ...filter } };

  const filters = (
    <div className="flex flex-col gap-3">
      <Segmented value={view} onValueChange={(v) => setView(v as View)} options={VIEWS} aria-label="Register" />
      {searchable && (
        <div className="flex flex-col gap-1.5">
          <div className="relative flex items-center sm:w-[380px]">
            <Icon name="search" className="pointer-events-none absolute left-3 text-ink-3" />
            <Input type="search" value={search} onChange={(e) => setSearch(e.target.value)} onKeyDown={(e) => e.key === "Escape" && setSearch("")} placeholder="Search bill number or customer" aria-label="Search bills" className="pr-3 pl-9" data-testid="sales-report-search" />
          </div>
          {tooShort && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
        </div>
      )}
      {view !== "TRENDS" && (
        <FilterBar onClear={() => { setSearch(""); setFrom(""); setTo(""); }} canClear={Boolean(search || from || to)} data-testid="sales-report-filters">
          <Field label="From" error={rangeBad ? "From must be on or before To." : undefined}>
            <DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Any date" />
          </Field>
          <Field label="To">
            <DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Any date" />
          </Field>
        </FilterBar>
      )}
    </div>
  );

  const shared = { loading: !rangeBad && query.isPending, emptyTitle: q || from || to ? "Nothing matches these filters." : "Nothing to show yet.", "data-testid": "sales-report" };
  const trendRows = trend.data?.months ?? [];
  const body =
    query.isError && !rangeBad ? (
      <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void query.refetch()} data-testid="sales-report-retry">Try again</Button>}>
        {problemMessage(query.error, "Couldn't load the sales report.")}
      </Callout>
    ) : view === "BILLS" ? (
      <DataTable label="Bill-wise sales" rows={bills.data?.items ?? []} getKey={(r) => r.invoiceId ?? ""} columns={BILL_COLUMNS} {...shared} />
    ) : view === "SHIFTS" ? (
      <DataTable label="POS register" rows={shifts.data?.items ?? []} getKey={(r) => r.shiftId ?? ""} columns={SHIFT_COLUMNS} {...shared} />
    ) : view === "RETURNS" ? (
      <DataTable label="Sales-return register" rows={returns.data?.items ?? []} getKey={(r) => r.id ?? ""} columns={RETURN_COLUMNS} {...shared} />
    ) : view === "TRENDS" ? (
      <div className="flex flex-col gap-6">
        {trendRows.length > 0 && (
          <div className="grid gap-6 lg:grid-cols-2">
            <TrendChart rows={trendRows} other="collected" label="Money collected" />
            <TrendChart rows={trendRows} other="purchases" label="Purchases" />
          </div>
        )}
        <DataTable label="Last 12 months" rows={trendRows} getKey={(r) => r.month ?? ""} columns={TREND_COLUMNS} {...shared} />
      </div>
    ) : (
      <DataTable label="Sales register" rows={groups.data?.items ?? []} getKey={(r) => r.key ?? ""} columns={groupColumns(grouping)} {...shared} />
    );

  return (
    <ReportPage
      {...header}
      description="Posted bills only. Drafts and cancelled bills are not counted."
      actions={
        <div className="flex flex-wrap items-center gap-3">
          {permissions.has("reporting.sales.view") && (
            <Link href="/reports/sales/items/" className="text-[13px] text-ink underline underline-offset-4">Item-wise sales</Link>
          )}
          {permissions.has("compliance.register.view") && (
            <Link href="/compliance/registers/" className="text-[13px] text-ink underline underline-offset-4">Compliance register</Link>
          )}
          {view !== "TRENDS" && <ExportButton permission={EXPORT_PERMISSION} disabled={rangeBad} request={{ ...exportRequest, fallbackName: "sales-report.csv" }} data-testid="sales-report-export" />}
        </div>
      }
      filters={filters}
      footer={view === "TRENDS" ? undefined : <Pagination page={page} size={SALES_REGISTER_PAGE_SIZE} totalItems={rangeBad ? 0 : (paged?.totalItems ?? 0)} totalPages={rangeBad ? 0 : (paged?.totalPages ?? 0)} onPageChange={setPage} busy={query.isFetching} noun="rows" />}
    >
      {body}
    </ReportPage>
  );
}
