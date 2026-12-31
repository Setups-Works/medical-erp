"use client";

import { useState } from "react";
import { useMutation, useQuery } from "@tanstack/react-query";
import { Button, Callout, DataTable, Field, PageHeader, Select, formatDate, formatMoney } from "@marunthagam/ui";
import { indiaToday } from "@/features/platform/utils";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { saveFile } from "./GstPeriod";

type Row = { code?: string; label?: string; taxable?: string; igst?: string; cgst?: string; sgst?: string };

/** Financial years run April to March; the newest first. */
const years = () => {
  const [year, month] = indiaToday().split("-").map(Number);
  const current = (month ?? 1) >= 4 ? (year ?? 0) : (year ?? 0) - 1;
  return Array.from({ length: 6 }, (_, back) => `${current - back}-${String((current - back + 1) % 100).padStart(2, "0")}`);
};

function Figures({ label, rows }: { label: string; rows: Row[] }) {
  return (
    <DataTable
      label={label}
      rows={rows}
      getKey={(r) => `${r.code ?? ""} ${r.label ?? ""}`}
      emptyTitle="Nothing to report."
      columns={[
        { key: "label", header: "Table", cell: (r) => `${r.code ?? ""} · ${r.label ?? ""}` },
        { key: "taxable", header: "Value", numeric: true, cell: (r) => formatMoney(r.taxable ?? "0") },
        { key: "igst", header: "IGST", numeric: true, cell: (r) => formatMoney(r.igst ?? "0") },
        { key: "cgst", header: "CGST", numeric: true, cell: (r) => formatMoney(r.cgst ?? "0") },
        { key: "sgst", header: "SGST", numeric: true, cell: (r) => formatMoney(r.sgst ?? "0") },
      ]}
    />
  );
}

/** /gst/composition (GST-07): the CMP-08 quarters and the GSTR-4 year of a composition company. */
export function CompositionReturnsScreen() {
  const allowed = usePermissions().has("taxation.report.view");
  const [year, setYear] = useState(() => years()[0] ?? "");
  const [companyId, setCompanyId] = useState("");
  const query = { year, companyId: companyId || undefined };
  const data = useQuery({ queryKey: keys.gstReturns("composition", year, companyId), queryFn: () => api.get("/api/v1/gst/composition", { query }), enabled: allowed });
  const download = useMutation({
    mutationFn: async (quarter?: number) =>
      saveFile((await api.download("/api/v1/gst/composition/export", { query: { ...query, quarter }, accept: "text/csv" })).blob, quarter ? `cmp08-${year}-q${quarter}.csv` : `gstr4-${year}.csv`),
  });
  if (!allowed) return <Callout tone="warning">You don&rsquo;t have permission to see GST returns.</Callout>;
  const companies = data.data?.companies ?? [];
  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="GST & Compliance" title="Composition returns" description="CMP-08 and GSTR-4 figures from your posted documents, to type into the GST portal. Interest, late fee and TDS/TCS credit are not included." />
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
      {data.isPending && <p className="text-[13px] text-ink-3">Preparing the year…</p>}
      {data.isError && <Callout tone="critical">{problemMessage(data.error, "Couldn't prepare the year.")}</Callout>}
      {download.isError && <Callout tone="critical">{problemMessage(download.error, "Couldn't make the file.")}</Callout>}
      {data.data && !data.data.composition && <Callout tone="warning">This company is not registered as Composition, so it does not file CMP-08 or GSTR-4.</Callout>}
      {data.data?.composition && (
        <>
          {(data.data.quarters ?? []).map((q) => (
            <section key={q.quarter} className="flex flex-col gap-2">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <h2 className="text-[13.5px] font-medium text-ink">
                  CMP-08 quarter {q.quarter} · due {formatDate(q.due ?? "")} · tax {formatMoney(q.taxPayable ?? "0")}
                </h2>
                <Button size="sm" variant="outline" disabled={download.isPending} onClick={() => download.mutate(q.quarter)}>
                  Download CSV
                </Button>
              </div>
              <Figures label={`CMP-08 quarter ${q.quarter}`} rows={q.rows ?? []} />
            </section>
          ))}
          <section className="flex flex-col gap-2">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <h2 className="text-[13.5px] font-medium text-ink">GSTR-4 for the year · due {formatDate(data.data.annualDue ?? "")}</h2>
              <Button size="sm" variant="outline" disabled={download.isPending} onClick={() => download.mutate(undefined)} data-nav="export">
                Download CSV
              </Button>
            </div>
            <Figures label="GSTR-4 tables" rows={data.data.annual ?? []} />
            <h3 className="text-[13.5px] font-medium text-ink">Table 4 by supplier and rate</h3>
            <Figures label="GSTR-4 Table 4 by supplier" rows={data.data.suppliers ?? []} />
          </section>
        </>
      )}
    </div>
  );
}
