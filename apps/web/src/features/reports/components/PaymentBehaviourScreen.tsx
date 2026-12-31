"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { isApiError, type PaymentBehaviourRow } from "@marunthagam/api-client";
import { Button, Callout, DataTable, DatePicker, Field, FilterBar, Pagination, ReportPage, Segmented, formatMoney, type TableColumn } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { ExportButton } from "./ExportButton";

const PERMISSION = "reporting.paybehaviour.view";
const PAGE_SIZE = 25;
const VIEWS = [
  { value: "CUSTOMER", label: "By customer" },
  { value: "AREA", label: "By area" },
] as const;
type By = (typeof VIEWS)[number]["value"];

const days = (v: number | null | undefined) => (v == null ? "—" : String(v));
const change = (v: number | null | undefined) => (v == null ? "—" : v > 0 ? `${v} slower` : v < 0 ? `${-v} faster` : "No change");

function columns(by: By): TableColumn<PaymentBehaviourRow>[] {
  return [
    { key: "name", header: by === "AREA" ? "Area" : "Customer", cell: (r) => r.name || "No address" },
    ...(by === "AREA"
      ? [{ key: "customers", header: "Customers", numeric: true, cell: (r: PaymentBehaviourRow) => r.customers }]
      : [{ key: "area", header: "Area", cell: (r: PaymentBehaviourRow) => r.area || "—" }]),
    { key: "paid", header: "Paid", numeric: true, cell: (r) => formatMoney(r.paid ?? "0") },
    { key: "bills", header: "Bills paid", numeric: true, cell: (r) => r.billsPaid },
    { key: "late", header: "Paid after due date", numeric: true, cell: (r) => r.billsPaidLate },
    { key: "days", header: "Average days to pay", numeric: true, cell: (r) => days(r.averageDays) },
    { key: "delay", header: "Average delay", numeric: true, cell: (r) => days(r.averageDelayDays) },
    { key: "previous", header: "Days before", numeric: true, cell: (r) => days(r.previousDays) },
    { key: "trend", header: "Change", cell: (r) => change(r.trendDays) },
  ];
}

/** Payment behaviour (/reports/payment-behaviour, RPT-19): how many days customers take, and who pays late. */
export function PaymentBehaviourScreen() {
  const permissions = usePermissions();
  const [by, setBy] = useState<By>("CUSTOMER");
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const rangeBad = Boolean(from && to && from > to);
  useEffect(() => setPage(0), [by, from, to]);

  const filter = { by, from: from || undefined, to: to || undefined };
  const query = useQuery({
    queryKey: keys.reports.paymentBehaviour(filter, page),
    queryFn: () => api.get("/api/v1/reports/payment-behaviour", { query: { ...filter, page, size: PAGE_SIZE } }),
    enabled: !rangeBad,
    placeholderData: keepPreviousData,
  });

  const header = { eyebrow: "Reports", title: "Payment behaviour" } as const;
  if ((!permissions.isPending && !permissions.isError && !permissions.has(PERMISSION)) || (query.isError && isApiError(query.error) && query.error.status === 403)) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see payment behaviour. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  return (
    <ReportPage
      {...header}
      description="From receipts matched to bills, weighted by amount. Without dates, the last 90 days, compared with the 90 before. Money on account and opening balances are not counted."
      actions={<ExportButton permission="reporting.paybehaviour.export" disabled={rangeBad} request={{ path: "/api/v1/reports/payment-behaviour/export", query: filter, fallbackName: "payment-behaviour.csv" }} data-testid="payment-behaviour-export" />}
      filters={
        <div className="flex flex-col gap-3">
          <Segmented value={by} onValueChange={(v) => setBy(v as By)} options={VIEWS} aria-label="Group by" />
          <FilterBar onClear={() => { setFrom(""); setTo(""); }} canClear={Boolean(from || to)}>
            <Field label="From" error={rangeBad ? "From must be on or before To." : undefined}>
              <DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Last 90 days" />
            </Field>
            <Field label="To">
              <DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Today" />
            </Field>
          </FilterBar>
        </div>
      }
      footer={<Pagination page={page} size={PAGE_SIZE} totalItems={rangeBad ? 0 : (query.data?.totalItems ?? 0)} totalPages={rangeBad ? 0 : (query.data?.totalPages ?? 0)} onPageChange={setPage} busy={query.isFetching} noun="rows" />}
    >
      {query.isError && !rangeBad ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void query.refetch()} data-testid="payment-behaviour-retry">Try again</Button>}>
          {problemMessage(query.error, "Couldn't load payment behaviour.")}
        </Callout>
      ) : (
        <DataTable label="Payment behaviour" rows={query.data?.items ?? []} getKey={(r) => r.key ?? ""} columns={columns(by)} loading={!rangeBad && query.isPending} emptyTitle="No bills were paid in this period." data-testid="payment-behaviour" />
      )}
    </ReportPage>
  );
}
