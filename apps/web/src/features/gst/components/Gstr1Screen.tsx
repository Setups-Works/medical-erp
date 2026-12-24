"use client";

import { useMutation, useQuery } from "@tanstack/react-query";
import { Button, Callout, DataTable, PageHeader, formatMoney } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { GstPeriodBar, saveFile, useGstPeriod } from "./GstPeriod";

/** /gst/gstr-1 (GST-03): prepare, check and export outward supplies. */
export function Gstr1Screen() {
  const allowed = usePermissions().has("taxation.report.view");
  const state = useGstPeriod();
  const data = useQuery({ queryKey: keys.gstReturns("gstr1", state.period, state.companyId), queryFn: () => api.get("/api/v1/gst/returns/gstr1", { query: state.query }), enabled: allowed });
  const download = useMutation({
    mutationFn: async (format: "json" | "csv") => saveFile((await api.download("/api/v1/gst/returns/gstr1/export", { query: { ...state.query, format }, accept: "application/json, text/csv" })).blob, `gstr1-${state.period}.${format}`),
  });
  if (!allowed) return <Callout tone="warning">You don&rsquo;t have permission to see GST returns.</Callout>;
  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="GST & Compliance" title="GSTR-1" description="Check the figures, then upload the file on the GST portal. Try it in the GST offline tool first." />
      <GstPeriodBar state={state} companies={data.data?.companies} selected={data.data?.companyId} />
      {data.isError && <Callout tone="critical">{problemMessage(data.error, "Couldn't prepare GSTR-1.")}</Callout>}
      {download.isError && <Callout tone="critical">{problemMessage(download.error, "Couldn't make the file.")}</Callout>}
      {(data.data?.issues?.length ?? 0) > 0 && (
        <Callout tone="warning">
          <ul data-testid="gst-issues">
            {data.data?.issues?.map((issue) => <li key={issue}>{issue}</li>)}
          </ul>
        </Callout>
      )}
      <div className="flex flex-wrap gap-2">
        <Button size="sm" loading={download.isPending} disabled={!data.data} onClick={() => download.mutate("json")}>
          Download JSON
        </Button>
        <Button size="sm" variant="ghost" disabled={!data.data} onClick={() => download.mutate("csv")} data-nav="export">
          Download CSV
        </Button>
      </div>
      <DataTable
        label="GSTR-1 sections"
        rows={data.data?.sections ?? []}
        getKey={(r) => r.code ?? ""}
        loading={data.isPending}
        emptyTitle="Nothing to report."
        columns={[
          { key: "label", header: "Section", cell: (r) => `${r.code ?? ""} · ${r.label ?? ""}` },
          { key: "docs", header: "Documents", numeric: true, cell: (r) => r.documents },
          { key: "taxable", header: "Taxable", numeric: true, cell: (r) => formatMoney(r.taxable ?? "0") },
          { key: "igst", header: "IGST", numeric: true, cell: (r) => formatMoney(r.igst ?? "0") },
          { key: "cgst", header: "CGST", numeric: true, cell: (r) => formatMoney(r.cgst ?? "0") },
          { key: "sgst", header: "SGST", numeric: true, cell: (r) => formatMoney(r.sgst ?? "0") },
        ]}
      />
    </div>
  );
}
