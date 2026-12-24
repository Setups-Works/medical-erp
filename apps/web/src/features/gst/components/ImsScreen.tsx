"use client";

import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Callout, DataTable, Field, Input, PageHeader, Select, formatMoney } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { GstPeriodBar, useGstPeriod } from "./GstPeriod";

const ACTIONS = [
  { value: "NONE", label: "No action" },
  { value: "ACCEPTED", label: "Accept" },
  { value: "REJECTED", label: "Reject" },
  { value: "PENDING", label: "Pending" },
];

/** /gst/ims (GST-14): accept, reject or keep pending each inward invoice. */
export function ImsScreen() {
  const permissions = usePermissions();
  const allowed = permissions.has("taxation.report.view");
  const manage = permissions.has("taxation.return.manage");
  const state = useGstPeriod();
  const qc = useQueryClient();
  const [remarks, setRemarks] = useState("");
  const key = keys.gstReturns("ims", state.period, state.companyId);
  const data = useQuery({ queryKey: key, queryFn: () => api.get("/api/v1/gst/ims", { query: state.query }), enabled: allowed });
  const act = useMutation({
    mutationFn: (v: { gstin: string; invoiceNo: string; action: string; remarks?: string }) => api.put("/api/v1/gst/ims", { query: state.query, body: v }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["gst", "returns"] }),
  });
  if (!allowed) return <Callout tone="warning">You don&rsquo;t have permission to see GST returns.</Callout>;
  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="GST & Compliance" title="Invoice Management System" description="Decide on each invoice in the GSTR-2B you imported under Reconciliation." />
      <Callout tone="info">These actions are kept in Marunthagam only. Repeat them on the GST portal: nothing is sent from here.</Callout>
      <GstPeriodBar state={state} companies={data.data?.companies} selected={data.data?.companyId} />
      {data.isError && <Callout tone="critical">{problemMessage(data.error, "Couldn't load the invoices.")}</Callout>}
      {act.isError && <Callout tone="critical">{problemMessage(act.error, "Couldn't save the action.")}</Callout>}
      {manage && (
        <Field label="Remarks (needed to reject)">
          <Input maxLength={200} value={remarks} onChange={(e) => setRemarks(e.target.value)} />
        </Field>
      )}
      <DataTable
        label="Inward invoices"
        rows={(data.data?.items ?? []).map((r, n) => ({ ...r, n }))}
        getKey={(r) => String(r.n)}
        loading={data.isPending}
        emptyTitle="Import this month's GSTR-2B under Reconciliation first."
        columns={[
          { key: "supplier", header: "Supplier", cell: (r) => r.supplier ?? r.gstin },
          { key: "no", header: "Invoice", cell: (r) => r.invoiceNo },
          { key: "taxable", header: "Taxable", numeric: true, cell: (r) => formatMoney(r.taxable ?? "0") },
          { key: "tax", header: "Tax", numeric: true, cell: (r) => formatMoney(r.tax ?? "0") },
          {
            key: "action",
            header: "Action",
            cell: (r) => <Select aria-label={`Action for ${r.invoiceNo ?? ""}`} disabled={!manage} value={r.action ?? "NONE"} options={ACTIONS} onValueChange={(action) => act.mutate({ gstin: r.gstin ?? "", invoiceNo: r.invoiceNo ?? "", action, remarks: remarks.trim() || undefined })} />,
          },
          { key: "remarks", header: "Remarks", cell: (r) => r.remarks },
        ]}
      />
    </div>
  );
}
