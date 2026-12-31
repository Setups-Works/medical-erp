"use client";

import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Badge, Button, Callout, DataTable, Field, Input, PageHeader, formatDate, formatMoney } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { GstPeriodBar, useGstPeriod } from "./GstPeriod";

/** /gst/itc (GST-10): input tax credit from purchases. */
export function ItcScreen() {
  const permissions = usePermissions();
  const allowed = permissions.has("taxation.report.view");
  const manage = permissions.has("taxation.return.manage");
  const state = useGstPeriod();
  const qc = useQueryClient();
  const [reason, setReason] = useState("");
  const data = useQuery({ queryKey: keys.gstReturns("itc", state.period, state.companyId), queryFn: () => api.get("/api/v1/gst/returns/itc", { query: state.query }), enabled: allowed });
  const block = useMutation({
    mutationFn: (v: { invoiceId: string; reason?: string }) => api.put("/api/v1/gst/returns/itc", { query: state.query, body: v }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["gst", "returns"] }),
  });
  if (!allowed) return <Callout tone="warning">You don&rsquo;t have permission to see GST returns.</Callout>;
  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="GST & Compliance" title="Input tax credit" description="Purchases from suppliers without a GSTIN carry no credit. Mark others you must not claim." />
      <GstPeriodBar state={state} companies={data.data?.companies} selected={data.data?.companyId} />
      {data.isError && <Callout tone="critical">{problemMessage(data.error, "Couldn't load the register.")}</Callout>}
      {block.isError && <Callout tone="critical">{problemMessage(block.error, "Couldn't change the credit.")}</Callout>}
      {data.data && (
        <p className="text-[13px] text-ink" data-testid="itc-totals">
          Credit to take {formatMoney(data.data.available ?? "0")} · not taken {formatMoney(data.data.blocked ?? "0")}
        </p>
      )}
      {manage && (
        <Field label="Reason for not taking credit (then press Block on a purchase)">
          <Input maxLength={200} value={reason} onChange={(e) => setReason(e.target.value)} />
        </Field>
      )}
      <DataTable
        label="Input tax credit"
        rows={(data.data?.items ?? []).map((r, n) => ({ ...r, n }))}
        getKey={(r) => String(r.n)}
        loading={data.isPending}
        emptyTitle="No purchases in this month."
        columns={[
          { key: "date", header: "Date", cell: (r) => (r.date ? formatDate(r.date) : "") },
          { key: "no", header: "Invoice", cell: (r) => `${r.invoiceNo ?? ""}${r.note ? " (return)" : ""}` },
          { key: "supplier", header: "Supplier", cell: (r) => r.supplier },
          { key: "taxable", header: "Taxable", numeric: true, cell: (r) => formatMoney(r.taxable ?? "0") },
          { key: "tax", header: "Tax", numeric: true, cell: (r) => formatMoney(r.tax ?? "0") },
          {
            key: "credit",
            header: "Credit",
            cell: (r) => (
              <span className="flex flex-wrap items-center gap-2">
                {r.eligible ? <Badge tint="green">Taken</Badge> : <Badge tint="red">{r.reason ?? "Not taken"}</Badge>}
                {manage && !r.note && r.invoiceId && r.gstin && (
                  <Button size="sm" variant="ghost" disabled={r.eligible && !reason.trim()} onClick={() => block.mutate({ invoiceId: r.invoiceId ?? "", reason: r.eligible ? reason.trim() : undefined })}>
                    {r.eligible ? "Block" : "Allow"}
                  </Button>
                )}
              </span>
            ),
          },
        ]}
      />
    </div>
  );
}
