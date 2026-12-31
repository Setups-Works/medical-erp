"use client";

import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { isApiError, type OutstandingGroupRow } from "@marunthagam/api-client";
import { Button, Callout, DataTable, DatePicker, Field, ReportPage, Segmented, formatDate, formatMoney, type TableColumn } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { ExportButton } from "./ExportButton";

const PERMISSION = "party.outstanding.view";
const SIDES = [
  { value: "RECEIVABLE", label: "Receivables" },
  { value: "PAYABLE", label: "Payables" },
];
const GROUPS = [
  { value: "AREA", label: "Area" },
  { value: "ROUTE", label: "Route" },
  { value: "SALESMAN", label: "Salesman" },
];
type Side = "RECEIVABLE" | "PAYABLE";
type Grouping = "AREA" | "ROUTE" | "SALESMAN";

/**
 * Outstanding by area / route (/reports/outstanding/by-area, RPT-17): balances and ageing as on a date, grouped by the
 * party's city, delivery route or salesman. Print (or save as PDF) with the browser; the WhatsApp link opens a message
 * with the totals for the person to send. Marunthagam sends nothing itself. Needs party.outstanding.view.
 */
export function OutstandingByAreaScreen() {
  const permissions = usePermissions();
  const [side, setSide] = useState<Side>("RECEIVABLE");
  const [chosen, setBy] = useState<Grouping>("AREA");
  const [asOf, setAsOf] = useState("");
  const by: Grouping = side === "PAYABLE" ? "AREA" : chosen;
  const params = { side, by, asOf: asOf || undefined };
  const query = useQuery({
    queryKey: keys.reports.outstandingGroups(params),
    queryFn: () => api.get("/api/v1/reports/outstanding/groups", { query: params }),
  });

  const header = { eyebrow: "Reports", title: "Outstanding by area / route" } as const;
  if ((!permissions.isPending && !permissions.isError && !permissions.has(PERMISSION)) || (query.isError && isApiError(query.error) && query.error.status === 403)) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see outstanding balances. Ask the business owner if you need them.</Callout>
      </ReportPage>
    );
  }

  const labels = query.data?.bucketLabels ?? [];
  const groupLabel = GROUPS.find((g) => g.value === by)!.label;
  const columns: TableColumn<OutstandingGroupRow>[] = [
    { key: "name", header: groupLabel, cell: (r) => r.name || `No ${groupLabel.toLowerCase()} recorded` },
    { key: "parties", header: "Parties", numeric: true, cell: (r) => r.parties },
    { key: "balance", header: "Outstanding", numeric: true, cell: (r) => formatMoney(r.balance ?? "0") },
    { key: "overdue", header: "Overdue", numeric: true, cell: (r) => formatMoney(r.overdue ?? "0") },
    ...labels.map((label, i) => ({ key: `b${i}`, header: label, numeric: true, cell: (r: OutstandingGroupRow) => formatMoney(r.buckets?.[i] ?? "0") })),
  ];
  const message = query.data
    ? [`Outstanding ${side === "PAYABLE" ? "payables" : "receivables"} as on ${formatDate(query.data.asOf ?? "")}`, `Total ${formatMoney(query.data.total ?? "0")}, overdue ${formatMoney(query.data.overdue ?? "0")}`, ...(query.data.items ?? []).slice(0, 20).map((r) => `${r.name || "Not recorded"}: ${formatMoney(r.balance ?? "0")}`)].join("\n")
    : "";

  return (
    <ReportPage
      {...header}
      description={query.data ? `Total ${formatMoney(query.data.total ?? "0")}, overdue ${formatMoney(query.data.overdue ?? "0")}, as on ${formatDate(query.data.asOf ?? "")}.` : "Balances and ageing, grouped."}
      actions={
        <div className="flex flex-wrap items-center gap-2 print:hidden">
          <Button variant="outline" size="sm" onClick={() => window.print()}>Print / save PDF</Button>
          <Button variant="outline" size="sm" disabled={!message} onClick={() => window.open(`https://wa.me/?text=${encodeURIComponent(message)}`, "_blank", "noopener,noreferrer")}>Share on WhatsApp</Button>
          <ExportButton permission="reporting.outstanding.export" request={{ path: "/api/v1/reports/outstanding/groups/export", query: params, fallbackName: "outstanding-grouped.csv" }} data-testid="outstanding-groups-export" />
        </div>
      }
      filters={
        <div className="flex flex-col gap-3 print:hidden">
          <div className="flex flex-wrap gap-3">
            <Segmented value={side} onValueChange={(v) => setSide(v as Side)} options={SIDES} aria-label="Receivables or payables" />
            <Segmented value={by} onValueChange={(v) => setBy(v as Grouping)} options={side === "PAYABLE" ? GROUPS.slice(0, 1) : GROUPS} aria-label="Group by" />
          </div>
          <Field label="As on" className="sm:w-[220px]">
            <DatePicker value={asOf} onChange={setAsOf} placeholder="Today" />
          </Field>
        </div>
      }
    >
      {query.data?.cutShort && <Callout tone="warning">This business has more parties than one report covers; the totals are not complete.</Callout>}
      {query.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void query.refetch()} data-testid="outstanding-groups-retry">Try again</Button>}>
          {problemMessage(query.error, "Couldn't load the outstanding report.")}
        </Callout>
      ) : (
        <DataTable label="Outstanding by group" rows={query.data?.items ?? []} getKey={(r) => r.name ?? ""} columns={columns} loading={query.isPending} emptyTitle="Nothing is outstanding." data-testid="outstanding-groups" />
      )}
    </ReportPage>
  );
}
