"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { isApiError, type GroupRegisterRow } from "@marunthagam/api-client";
import { Button, Callout, DataTable, DatePicker, Field, FilterBar, Pagination, ReportPage, Segmented, formatMoney, type TableColumn } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { ExportButton } from "./ExportButton";

const PERMISSION = "reporting.groups.view";
const PAGE_SIZE = 25;
const VIEWS = [
  { value: "GROUP", label: "Product group" },
  { value: "CATEGORY", label: "Category" },
  { value: "BRAND", label: "Brand" },
  { value: "MANUFACTURER", label: "Manufacturer" },
] as const;
type By = (typeof VIEWS)[number]["value"];

/** Today's date in India as yyyy-mm-dd. */
const today = () => new Date(Date.now() + 19_800_000).toISOString().slice(0, 10); // IST is UTC+05:30

function columns(by: By): TableColumn<GroupRegisterRow>[] {
  return [
    { key: "name", header: VIEWS.find((v) => v.value === by)?.label ?? "Name", cell: (r) => r.name || "Not set" },
    { key: "qty", header: "Net quantity", numeric: true, cell: (r) => r.qty },
    { key: "amount", header: "Net sales before GST", numeric: true, cell: (r) => formatMoney(r.amount ?? "0") },
    { key: "margin", header: "Margin", numeric: true, cell: (r) => (r.margin == null ? "—" : formatMoney(r.margin)) },
    { key: "previous", header: "Previous period", numeric: true, cell: (r) => formatMoney(r.previousAmount ?? "0") },
    { key: "growth", header: "Growth %", numeric: true, cell: (r) => (r.growthPct == null ? "—" : `${r.growthPct}%`) },
  ];
}

/** Group register (/reports/groups, RPT-22): net sales, margin and growth by group, category, brand or maker. */
export function GroupRegisterScreen() {
  const permissions = usePermissions();
  const [by, setBy] = useState<By>("GROUP");
  const [from, setFrom] = useState(() => `${today().slice(0, 8)}01`);
  const [to, setTo] = useState(today);
  const [page, setPage] = useState(0);
  const rangeBad = !from || !to || from > to;
  useEffect(() => setPage(0), [by, from, to]);

  const range = { by, from, to };
  const query = useQuery({
    queryKey: keys.reports.groups(range, page),
    queryFn: () => api.get("/api/v1/reports/groups", { query: { ...range, page, size: PAGE_SIZE } }),
    enabled: !rangeBad,
    placeholderData: keepPreviousData,
  });

  const header = { eyebrow: "Reports", title: "Group register" } as const;
  if ((!permissions.isPending && !permissions.isError && !permissions.has(PERMISSION)) || (query.isError && isApiError(query.error) && query.error.status === 403)) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see the group register. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  return (
    <ReportPage
      {...header}
      description="Posted bills less posted returns. Growth compares with the period of the same length just before. Margin uses batch cost, before returns."
      actions={<ExportButton permission="reporting.groups.export" disabled={rangeBad} request={{ path: "/api/v1/reports/groups/export", query: range, fallbackName: "group-register.csv" }} data-testid="group-register-export" />}
      filters={
        <div className="flex flex-col gap-3">
          <Segmented value={by} onValueChange={(v) => setBy(v as By)} options={VIEWS} aria-label="Group by" />
          <FilterBar>
            <Field label="From" error={rangeBad ? "Choose a From date on or before To." : undefined}>
              <DatePicker value={from} onChange={setFrom} max={to || undefined} />
            </Field>
            <Field label="To">
              <DatePicker value={to} onChange={setTo} min={from || undefined} />
            </Field>
          </FilterBar>
        </div>
      }
      footer={<Pagination page={page} size={PAGE_SIZE} totalItems={rangeBad ? 0 : (query.data?.totalItems ?? 0)} totalPages={rangeBad ? 0 : (query.data?.totalPages ?? 0)} onPageChange={setPage} busy={query.isFetching} noun="rows" />}
    >
      {query.isError && !rangeBad ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void query.refetch()} data-testid="group-register-retry">Try again</Button>}>
          {problemMessage(query.error, "Couldn't load the group register.")}
        </Callout>
      ) : (
        <DataTable label="Group register" rows={query.data?.items ?? []} getKey={(r) => r.key ?? ""} columns={columns(by)} loading={!rangeBad && query.isPending} emptyTitle="Nothing was sold in this period." data-testid="group-register" />
      )}
    </ReportPage>
  );
}
