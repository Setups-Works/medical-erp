"use client";

import { useState } from "react";
import { useMutation, useQuery } from "@tanstack/react-query";
import { Button, Callout, Card, DataTable, DatePicker, Field, FilterBar, ReportPage, type TableColumn } from "@marunthagam/ui";
import { triggerBlobDownload } from "@/features/admin/imports/queries";
import { fileNameFromDisposition } from "@/features/catalog/utils";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { CommissionVouchers } from "./CommissionVouchers";

export type ReportKind = "gst" | "cash-flow" | "commissions" | "retention";

const CONFIG = {
  gst: { title: "Tax report", description: "Output and input GST by rate.", permission: "reporting.gst", path: "/api/v1/reports/gst", exportPath: "/api/v1/reports/gst/export" },
  "cash-flow": { title: "Cash flow report", description: "Where cash and bank money came from and went.", permission: "reporting.cashflow", path: "/api/v1/reports/cash-flow", exportPath: "/api/v1/reports/cash-flow/export" },
  commissions: { title: "Commission & TDS register", description: "Each salesman's commission and any tax deducted.", permission: "reporting.commission", path: "/api/v1/reports/commissions", exportPath: "/api/v1/reports/commissions/export" },
  retention: { title: "Customer retention", description: "New, repeat and lapsed customers, and refills on time.", permission: "reporting.retention", path: "/api/v1/reports/retention", exportPath: "/api/v1/reports/retention/export" },
} as const;

/** A period, a table and its totals: RPT-08, ACX-12, RPT-21 and ANX-09. */
export function ReportTableScreen({ kind }: { kind: ReportKind }) {
  const config = CONFIG[kind];
  const permissions = usePermissions();
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const rangeBad = Boolean(from && to && from > to);
  const query = { from: from || undefined, to: to || undefined };
  const allowed = permissions.has(`${config.permission}.view`);
  const report = useQuery({ queryKey: keys.analyticsReport(kind, query), queryFn: () => api.get(config.path, { query }), enabled: allowed && !rangeBad });
  const download = useMutation({
    mutationFn: async () => {
      const res = await api.download(config.exportPath, { query, accept: "text/csv, application/problem+json;q=0.9" });
      triggerBlobDownload(res.blob, fileNameFromDisposition(res.contentDisposition, `${kind}.csv`));
    },
  });
  const header = { title: config.title, description: config.description };
  if (!permissions.isPending && !allowed) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see this report.</Callout>
      </ReportPage>
    );
  }
  const data = report.data;
  const empty: TableColumn<string[]>[] = [{ key: "0", header: "Report", cell: () => null }];
  const columns: TableColumn<string[]>[] = (data?.columns ?? []).map((name, i) => ({ key: String(i), header: name, cell: (row) => row[i] }));
  return (
    <ReportPage {...header}>
      <FilterBar>
        <Field label="From" error={rangeBad ? "From must be on or before To." : undefined}>
          <DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Last 6 months" />
        </Field>
        <Field label="To">
          <DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Today" />
        </Field>
        {permissions.has(`${config.permission}.export`) && (
          <Button size="sm" variant="outline" loading={download.isPending} onClick={() => download.mutate()} data-nav="export">
            Download CSV
          </Button>
        )}
      </FilterBar>
      {report.isError && <Callout tone="critical">{problemMessage(report.error, "Couldn't load the report.")}</Callout>}
      {download.isError && <Callout tone="critical">{problemMessage(download.error, "Couldn't download the report.")}</Callout>}
      {data && (
        <>
          <p className="text-[12.5px] text-ink-3">{data.note}</p>
          <div className="grid gap-3 sm:grid-cols-3" data-testid="report-totals">
            {(data.totals ?? []).map((t) => (
              <Card key={t.label} className="p-3">
                <p className="text-[12px] text-ink-3">{t.label}</p>
                <p className="text-[16px] font-medium text-ink">{t.value}</p>
              </Card>
            ))}
          </div>
        </>
      )}
      <DataTable columns={columns.length ? columns : empty} rows={(data?.rows ?? []) as string[][]} getKey={(row) => row.join("|")} loading={report.isLoading} emptyTitle="Nothing in this period." label={config.title} />
      {kind === "commissions" && <CommissionVouchers />}
    </ReportPage>
  );
}
