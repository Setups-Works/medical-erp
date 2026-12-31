"use client";

import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Badge, Callout, DataTable, Field, Input, PageHeader, formatMoney } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { parse2b } from "../parse2b";
import { GstPeriodBar, useGstPeriod } from "./GstPeriod";

const LABEL: Record<string, string> = { MATCHED: "Matched", MISMATCH: "Tax differs", ONLY_PORTAL: "Only in GSTR-2B", ONLY_BOOKS: "Only in books", REJECTED: "Rejected in IMS", PENDING: "Pending in IMS" };

/** /gst/reconciliation (GST-05): purchases against GSTR-2B. */
export function GstReconciliationScreen() {
  const permissions = usePermissions();
  const allowed = permissions.has("taxation.report.view");
  const state = useGstPeriod();
  const qc = useQueryClient();
  const [fileError, setFileError] = useState<string | null>(null);
  const key = keys.gstReturns("reconciliation", state.period, state.companyId);
  const data = useQuery({ queryKey: key, queryFn: () => api.get("/api/v1/gst/returns/reconciliation", { query: state.query }), enabled: allowed });
  const upload = useMutation({
    mutationFn: (lines: NonNullable<ReturnType<typeof parse2b>>) => api.post("/api/v1/gst/returns/reconciliation", { query: state.query, body: { lines } }),
    onSuccess: (result) => qc.setQueryData(key, result),
  });
  async function read(file: File | undefined) {
    if (!file) return;
    const lines = parse2b(await file.text());
    setFileError(lines ? null : "That isn't a GSTR-2B JSON file with supplier invoices.");
    if (lines) upload.mutate(lines);
  }
  if (!allowed) return <Callout tone="warning">You don&rsquo;t have permission to see GST returns.</Callout>;
  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="GST & Compliance" title="GST reconciliation" description="Compare your purchases with the GSTR-2B you download from the GST portal." />
      <GstPeriodBar state={state} companies={data.data?.companies} selected={data.data?.companyId} />
      {permissions.has("taxation.return.manage") && (
        <Field label="GSTR-2B JSON file for this month" error={fileError ?? undefined}>
          <Input type="file" accept="application/json,.json" data-testid="gstr2b-file" onChange={(e) => void read(e.target.files?.[0])} />
        </Field>
      )}
      {data.isError && <Callout tone="critical">{problemMessage(data.error, "Couldn't reconcile.")}</Callout>}
      {upload.isError && <Callout tone="critical">{problemMessage(upload.error, "Couldn't import the file.")}</Callout>}
      {data.data && !data.data.imported && <Callout tone="info">No GSTR-2B has been imported for this month.</Callout>}
      {data.data && (
        <p className="text-[13px] text-ink">
          Matched {data.data.matched ?? 0} · differs {data.data.mismatched ?? 0} · only in 2B {data.data.onlyPortal ?? 0} · only in books {data.data.onlyBooks ?? 0}
        </p>
      )}
      <DataTable
        label="Reconciliation"
        rows={(data.data?.items ?? []).map((r, n) => ({ ...r, n }))}
        getKey={(r) => String(r.n)}
        loading={data.isPending}
        emptyTitle="Nothing to compare."
        columns={[
          { key: "status", header: "Result", cell: (r) => <Badge tint={r.status === "MATCHED" ? "green" : "red"}>{LABEL[r.status ?? ""] ?? r.status}</Badge> },
          { key: "supplier", header: "Supplier", cell: (r) => r.supplier ?? r.gstin },
          { key: "no", header: "Invoice", cell: (r) => r.invoiceNo },
          { key: "books", header: "Books tax", numeric: true, cell: (r) => (r.booksTax ? formatMoney(r.booksTax) : "") },
          { key: "portal", header: "2B tax", numeric: true, cell: (r) => (r.portalTax ? formatMoney(r.portalTax) : "") },
        ]}
      />
    </div>
  );
}
