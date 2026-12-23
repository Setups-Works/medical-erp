"use client";

import { useMutation, useQuery } from "@tanstack/react-query";
import { Button, Callout, DataTable, PageHeader, formatMoney } from "@meno/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { GstPeriodBar, saveFile, useGstPeriod } from "./GstPeriod";

/** /gst/gstr-3b (GST-04): the month's tax summary. */
export function Gstr3bScreen() {
  const allowed = usePermissions().has("taxation.report.view");
  const state = useGstPeriod();
  const data = useQuery({ queryKey: keys.gstReturns("gstr3b", state.period, state.companyId), queryFn: () => api.get("/api/v1/gst/returns/gstr3b", { query: state.query }), enabled: allowed });
  const download = useMutation({
    mutationFn: async () => saveFile((await api.download("/api/v1/gst/returns/gstr3b/export", { query: state.query })).blob, `gstr3b-${state.period}.json`),
  });
  if (!allowed) return <Callout tone="warning">You don&rsquo;t have permission to see GST returns.</Callout>;
  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="GST & Compliance" title="GSTR-3B" description="Reverse charge supplies are not included: add them on the portal." />
      <GstPeriodBar state={state} companies={data.data?.companies} selected={data.data?.companyId} />
      {data.isError && <Callout tone="critical">{problemMessage(data.error, "Couldn't prepare GSTR-3B.")}</Callout>}
      {download.isError && <Callout tone="critical">{problemMessage(download.error, "Couldn't make the file.")}</Callout>}
      {data.data && (
        <p className="text-[13px] text-ink" data-testid="cash-payable">
          Output tax {formatMoney(data.data.outputTax ?? "0")} · credit {formatMoney(data.data.inputCredit ?? "0")} · payable in cash {formatMoney(data.data.cashPayable ?? "0")}
        </p>
      )}
      <div>
        <Button size="sm" loading={download.isPending} disabled={!data.data} onClick={() => download.mutate()}>
          Download
        </Button>
      </div>
      <DataTable
        label="GSTR-3B"
        rows={data.data?.rows ?? []}
        getKey={(r) => r.code ?? ""}
        loading={data.isPending}
        emptyTitle="Nothing to report."
        columns={[
          { key: "label", header: "Table", cell: (r) => `${r.code ?? ""} · ${r.label ?? ""}` },
          { key: "taxable", header: "Taxable", numeric: true, cell: (r) => formatMoney(r.taxable ?? "0") },
          { key: "igst", header: "IGST", numeric: true, cell: (r) => formatMoney(r.igst ?? "0") },
          { key: "cgst", header: "CGST", numeric: true, cell: (r) => formatMoney(r.cgst ?? "0") },
          { key: "sgst", header: "SGST", numeric: true, cell: (r) => formatMoney(r.sgst ?? "0") },
          { key: "cess", header: "Cess", numeric: true, cell: (r) => formatMoney(r.cess ?? "0") },
        ]}
      />
    </div>
  );
}
