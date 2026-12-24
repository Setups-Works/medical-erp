"use client";

import { useEffect, useState } from "react";
import type { CounterShiftRow, StaffPerformanceRow } from "@marunthagam/api-client";
import { Callout, Card, DataTable, DatePicker, Field, FilterBar, Pagination, ReportPage, SearchInput, Segmented, formatDate, formatInstantInZone, formatMoney, type TableColumn } from "@marunthagam/ui";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { ExportButton } from "@/features/reports/components/ExportButton";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { STAFF_PAGE_SIZE, useStaffCounters, useStaffPerformance } from "../queries";

const VIEWS = [{ value: "USER", label: "Person" }, { value: "SALESMAN", label: "Salesman" }, { value: "BRANCH", label: "Outlet" }, { value: "COUNTER", label: "Counter shifts" }];
const WHO: Record<string, string> = { USER: "Person", SALESMAN: "Salesman", BRANCH: "Outlet" };
const ZONE = "Asia/Kolkata";

/**
 * Staff performance (/reports/staff-performance, ANX-08): per person (who made the bill), salesman (on the customer's sales setup) or outlet, the bills, sales, average bill, discounts given, sales returns and
 * cancelled bills; and the counter shifts. Information only: nothing is ranked or judged. Needs reporting.staff.view; the download needs reporting.staff.export.
 */
export function StaffPerformanceScreen() {
  const permissions = usePermissions();
  const allowed = permissions.has("reporting.staff.view");
  const [view, setView] = useState("USER");
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  useEffect(() => setPage(0), [view, q, from, to]);
  const rangeBad = Boolean(from && to && from > to);
  const filter = { q, from: from || undefined, to: to || undefined };
  const isCounter = view === "COUNTER";
  const people = useStaffPerformance(view, rangeBad ? {} : filter, page, allowed && !rangeBad && !isCounter);
  const counters = useStaffCounters(rangeBad ? {} : filter, page, allowed && !rangeBad && isCounter);
  const header = { eyebrow: "Reports", title: "Staff performance", description: "Sales, discounts, returns and cancellations by person, salesman, outlet and counter." };
  if (!permissions.isPending && !allowed) {
    return <ReportPage {...header}><Callout tone="warning">You don&rsquo;t have permission to see this report. Ask the business owner if you need it.</Callout></ReportPage>;
  }
  const cols: TableColumn<StaffPerformanceRow>[] = [
    { key: "name", header: WHO[view] ?? "Name", cell: (r) => r.name },
    { key: "bills", header: "Bills", numeric: true, cell: (r) => r.bills },
    { key: "sales", header: "Sales", numeric: true, cell: (r) => <span className="font-medium text-ink">{formatMoney(r.sales)}</span> },
    { key: "avg", header: "Average bill", numeric: true, cell: (r) => formatMoney(r.averageBill) },
    { key: "disc", header: "Discount", numeric: true, cell: (r) => (Number(r.discount) > 0 ? `${formatMoney(r.discount)}${r.discountPct ? ` (${r.discountPct}%)` : ""}` : "") },
    { key: "ret", header: "Returns", numeric: true, cell: (r) => (r.returns ? `${r.returns} · ${formatMoney(r.returned)}` : "") },
    { key: "can", header: "Cancelled bills", numeric: true, cell: (r) => (r.cancelled ? `${r.cancelled} · ${formatMoney(r.cancelledValue)}` : "") },
  ];
  const counterCols: TableColumn<CounterShiftRow>[] = [
    { key: "cashier", header: "Cashier", cell: (r) => r.cashierName },
    { key: "outlet", header: "Outlet", cell: (r) => r.branchName },
    { key: "open", header: "Opened", cell: (r) => (r.openedAt ? formatInstantInZone(r.openedAt, ZONE) : "") },
    { key: "close", header: "Closed", cell: (r) => (r.closedAt ? formatInstantInZone(r.closedAt, ZONE) : "Open") },
    { key: "bills", header: "Bills", numeric: true, cell: (r) => r.bills },
    { key: "sales", header: "Sales", numeric: true, cell: (r) => formatMoney(r.sales) },
    { key: "avg", header: "Average bill", numeric: true, cell: (r) => formatMoney(r.averageBill) },
  ];
  const filters = (
    <div className="flex flex-col gap-3">
      <Segmented aria-label="View" value={view} onValueChange={setView} options={VIEWS} />
      {!isCounter && <SearchInput value={search} onChange={setSearch} placeholder="Search by name" label="Search staff" data-testid="sp-search" />}
      {search.trim().length > 0 && search.trim().length < MIN_SEARCH && !isCounter && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
      <FilterBar onClear={() => { setSearch(""); setFrom(""); setTo(""); }} canClear={Boolean(search || from || to)} data-testid="sp-filters">
        <Field label="From" error={rangeBad ? "From must be on or before To." : undefined}><DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Last 30 days" /></Field>
        <Field label="To"><DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Today" /></Field>
      </FilterBar>
    </div>
  );
  const p = people.data;
  const c = counters.data;
  const active = isCounter ? counters : people;
  return (
    <ReportPage {...header} filters={filters}
      actions={isCounter ? undefined : <ExportButton permission="reporting.staff.export" disabled={rangeBad} request={{ path: "/api/v1/reports/staff-performance/export", query: { by: view, q, from: from || undefined, to: to || undefined }, fallbackName: "staff-performance.csv" }} data-testid="sp-export" />}
      footer={<Pagination page={page} size={STAFF_PAGE_SIZE} totalItems={(isCounter ? c?.totalItems : p?.totalItems) ?? 0} totalPages={(isCounter ? c?.totalPages : p?.totalPages) ?? 0} onPageChange={setPage} busy={active.isFetching} noun={isCounter ? "shifts" : "rows"} />}
    >
      {active.isError && !rangeBad ? <Callout tone="critical">{problemMessage(active.error, "Couldn’t load the report.")}</Callout> : (
        <div className="flex flex-col gap-3">
          {!isCounter && p?.totals && (
            <>
              <p className="text-[12.5px] text-ink-3" data-testid="sp-period">{formatDate(p.from ?? "")} to {formatDate(p.to ?? "")}. Bills cancelled are counted in the period they were cancelled, for whoever made the bill.</p>
              <dl className="grid grid-cols-2 gap-3 md:grid-cols-5" data-testid="sp-summary">
                {[["Bills", String(p.totals.bills)], ["Sales", formatMoney(p.totals.sales)], ["Average bill", formatMoney(p.totals.averageBill)], ["Discounts", formatMoney(p.totals.discount)], ["Returned", formatMoney(p.totals.returned)]].map(([label, value]) => (
                  <Card key={label} className="flex flex-col gap-1 p-4"><dt className="text-[12px] text-ink-3">{label}</dt><dd className="font-display text-[20px] leading-none font-semibold tabular-nums text-ink" data-testid={`sp-total-${label?.toLowerCase().replace(" ", "-")}`}>{value}</dd></Card>
                ))}
              </dl>
            </>
          )}
          {isCounter
            ? <DataTable label="Counter shifts" rows={rangeBad ? [] : (c?.items ?? [])} getKey={(r) => r.shiftId ?? ""} columns={counterCols} loading={!rangeBad && counters.isPending} emptyTitle="No counter shift in this period." data-testid="sp-counters" />
            : <DataTable label="Staff performance" rows={rangeBad ? [] : (p?.items ?? [])} getKey={(r) => r.key ?? "none"} columns={cols} loading={!rangeBad && people.isPending} emptyTitle="Nothing matches." data-testid="sp-table" />}
        </div>
      )}
    </ReportPage>
  );
}
