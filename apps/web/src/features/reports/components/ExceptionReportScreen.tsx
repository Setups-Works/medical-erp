"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { isApiError, type ExceptionDayRow, type ExceptionRow } from "@marunthagam/api-client";
import { Button, Callout, DataTable, DatePicker, Field, FilterBar, Pagination, ReportPage, Segmented, Select, formatDate, formatInstantInZone, formatMoney, type TableColumn } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { ExportButton } from "./ExportButton";

const PERMISSION = "reporting.exceptions.view";
const PAGE_SIZE = 25;
const ALL = "ALL";
const KINDS = {
  CANCELLED: "Cancelled bill",
  BACK_DATED: "Back-dated bill",
  REPRINTED: "Reprinted bill",
  BELOW_COST: "Sold below cost",
  DISCOUNT_APPROVED: "Discount above the limit",
  FEFO_OVERRIDE: "Later batch sold first",
  DRAFT_DISCARDED: "Held bill discarded",
  NO_STOCK: "Refused: not enough stock",
} as const;
type Kind = keyof typeof KINDS;
const kindLabel = (k: string | undefined) => KINDS[k as Kind] ?? k ?? "";
const VIEWS = [
  { value: "LIST", label: "Exceptions" },
  { value: "USERS", label: "By user and day" },
] as const;

const COLUMNS: TableColumn<ExceptionRow>[] = [
  { key: "kind", header: "Exception", cell: (r) => kindLabel(r.kind) },
  { key: "at", header: "When", cell: (r) => formatInstantInZone(r.at ?? "", "Asia/Kolkata") },
  { key: "user", header: "User", cell: (r) => r.userName ?? "—" },
  { key: "branch", header: "Branch", cell: (r) => r.branchName ?? "—" },
  { key: "doc", header: "Document", cell: (r) => r.docNo ?? "—" },
  { key: "detail", header: "Detail", cell: (r) => r.detail ?? "—" },
  { key: "amount", header: "Amount", numeric: true, cell: (r) => (r.amount == null ? "—" : formatMoney(r.amount)) },
];

const DAY_COLUMNS: TableColumn<ExceptionDayRow>[] = [
  { key: "day", header: "Day", cell: (r) => formatDate(r.day ?? "") },
  { key: "user", header: "User", cell: (r) => r.userName ?? "—" },
  { key: "kind", header: "Exception", cell: (r) => kindLabel(r.kind) },
  { key: "count", header: "Times", numeric: true, cell: (r) => r.count },
];

/** Exception report (/reports/exceptions, RPT-18): bills that need a second look, and who did them. Read-only. */
export function ExceptionReportScreen() {
  const permissions = usePermissions();
  const [view, setView] = useState<"LIST" | "USERS">("LIST");
  const [kind, setKind] = useState<string>(ALL);
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const rangeBad = Boolean(from && to && from > to);
  useEffect(() => setPage(0), [view, kind, from, to]);

  const filter = { kind: kind === ALL ? undefined : (kind as Kind), from: from || undefined, to: to || undefined };
  const list = useQuery({
    queryKey: keys.reports.exceptions("LIST", filter, page),
    queryFn: () => api.get("/api/v1/reports/exceptions", { query: { ...filter, page, size: PAGE_SIZE } }),
    enabled: view === "LIST" && !rangeBad,
    placeholderData: keepPreviousData,
  });
  const users = useQuery({
    queryKey: keys.reports.exceptions("USERS", filter, page),
    queryFn: () => api.get("/api/v1/reports/exceptions/by-user", { query: { ...filter, page, size: PAGE_SIZE } }),
    enabled: view === "USERS" && !rangeBad,
    placeholderData: keepPreviousData,
  });
  const query = view === "LIST" ? list : users;

  const header = { eyebrow: "Reports", title: "Exception report" } as const;
  if ((!permissions.isPending && !permissions.isError && !permissions.has(PERMISSION)) || (query.isError && isApiError(query.error) && query.error.status === 403)) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see the exception report. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  const filtered = Boolean(kind !== ALL || from || to);
  const shared = { loading: !rangeBad && query.isPending, emptyTitle: filtered ? "No exceptions match these filters." : "No exceptions so far.", "data-testid": "exception-report" };

  return (
    <ReportPage
      {...header}
      description="Cancelled, back-dated, reprinted, below-cost and override bills. Bills are never edited after posting; held bills are the only drafts, so discarded ones are listed."
      actions={<ExportButton permission="reporting.exceptions.export" disabled={rangeBad} request={{ path: "/api/v1/reports/exceptions/export", query: filter, fallbackName: "exceptions.csv" }} data-testid="exception-report-export" />}
      filters={
        <div className="flex flex-col gap-3">
          <Segmented value={view} onValueChange={(v) => setView(v as "LIST" | "USERS")} options={VIEWS} aria-label="View" />
          <FilterBar onClear={() => { setKind(ALL); setFrom(""); setTo(""); }} canClear={filtered}>
            <Field label="Exception">
              <Select value={kind} onValueChange={setKind} options={[{ value: ALL, label: "All exceptions" }, ...Object.entries(KINDS).map(([value, label]) => ({ value, label }))]} data-testid="exception-kind" />
            </Field>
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
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void query.refetch()} data-testid="exception-report-retry">Try again</Button>}>
          {problemMessage(query.error, "Couldn't load the exception report.")}
        </Callout>
      ) : view === "LIST" ? (
        <DataTable label="Exceptions" rows={list.data?.items ?? []} getKey={(r) => `${r.kind}-${r.at}-${r.docNo}-${r.detail}`} columns={COLUMNS} {...shared} />
      ) : (
        <DataTable label="Exceptions by user and day" rows={users.data?.items ?? []} getKey={(r) => `${r.day}-${r.userName}-${r.kind}`} columns={DAY_COLUMNS} {...shared} />
      )}
    </ReportPage>
  );
}
