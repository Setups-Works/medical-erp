"use client";

import { useState } from "react";
import { useMutation, useQuery } from "@tanstack/react-query";
import { Button, Callout, DataTable, Field, PageHeader, Select, formatMoney } from "@marunthagam/ui";
import { indiaToday } from "@/features/platform/utils";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { saveFile } from "./GstPeriod";

/** Financial years run April to March; the newest first. */
const years = () => {
  const [year, month] = indiaToday().split("-").map(Number);
  const current = (month ?? 1) >= 4 ? (year ?? 0) : (year ?? 0) - 1;
  return Array.from({ length: 6 }, (_, back) => `${current - back}-${String((current - back + 1) % 100).padStart(2, "0")}`);
};

/** /gst/gstr-9 (GST-13): the annual return's figures. */
export function Gstr9Screen() {
  const allowed = usePermissions().has("taxation.report.view");
  const [year, setYear] = useState(() => years()[0] ?? "");
  const [companyId, setCompanyId] = useState("");
  const query = { year, companyId: companyId || undefined };
  const data = useQuery({ queryKey: keys.gstReturns("gstr9", year, companyId), queryFn: () => api.get("/api/v1/gst/gstr9", { query }), enabled: allowed });
  const download = useMutation({
    mutationFn: async () => saveFile((await api.download("/api/v1/gst/gstr9/export", { query, accept: "text/csv" })).blob, `gstr9-${year}.csv`),
  });
  if (!allowed) return <Callout tone="warning">You don&rsquo;t have permission to see GST returns.</Callout>;
  const companies = data.data?.companies ?? [];
  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="GST & Compliance" title="GSTR-9 summary" description="The year's figures from your posted documents, to check while filling GSTR-9 on the portal." />
      <div className="grid gap-3 sm:grid-cols-3">
        <Field label="Financial year">
          <Select value={year} onValueChange={setYear} options={years().map((v) => ({ value: v, label: v }))} />
        </Field>
        {companies.length > 1 && (
          <Field label="Company">
            <Select value={companyId || data.data?.companyId || ""} onValueChange={setCompanyId} options={companies.map((c) => ({ value: c.id ?? "", label: `${c.name ?? ""} ${c.gstin ?? ""}`.trim() }))} />
          </Field>
        )}
      </div>
      {data.isError && <Callout tone="critical">{problemMessage(data.error, "Couldn't prepare the year.")}</Callout>}
      {download.isError && <Callout tone="critical">{problemMessage(download.error, "Couldn't make the file.")}</Callout>}
      <div>
        <Button size="sm" loading={download.isPending} disabled={!data.data} onClick={() => download.mutate()} data-nav="export">
          Download CSV
        </Button>
      </div>
      <DataTable
        label="GSTR-9 tables"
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
        ]}
      />
      <DataTable
        label="HSN summary"
        rows={(data.data?.hsn ?? []).map((r, n) => ({ ...r, n }))}
        getKey={(r) => String(r.n)}
        loading={data.isPending}
        emptyTitle="No HSN lines."
        columns={[
          { key: "hsn", header: "HSN", cell: (r) => r.hsn },
          { key: "rate", header: "Rate %", numeric: true, cell: (r) => r.rate },
          { key: "qty", header: "Quantity", numeric: true, cell: (r) => r.qty },
          { key: "taxable", header: "Taxable", numeric: true, cell: (r) => formatMoney(r.taxable ?? "0") },
          { key: "tax", header: "Tax", numeric: true, cell: (r) => formatMoney(r.tax ?? "0") },
        ]}
      />
    </div>
  );
}
