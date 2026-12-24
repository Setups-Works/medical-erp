"use client";

import { useState } from "react";
import { useMutation, useQuery } from "@tanstack/react-query";
import { Button, Callout, DataTable, DatePicker, Field, PageHeader, Select, formatDate } from "@marunthagam/ui";
import { saveFile } from "@/features/gst/components/GstPeriod";
import { indiaToday } from "@/features/platform/utils";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";

const ALL = "ALL";

/** /compliance/controlled-stock (CMP-10). */
export function ControlledStockScreen() {
  const allowed = usePermissions().has("compliance.register.view");
  const [from, setFrom] = useState("");
  const [to, setTo] = useState(() => indiaToday());
  const [schedule, setSchedule] = useState(ALL);
  const query = { from: from || undefined, to: to || undefined, schedule: schedule === ALL ? undefined : schedule };
  const data = useQuery({ queryKey: keys.controlledStock(from, to, schedule), queryFn: () => api.get("/api/v1/compliance/controlled-stock", { query }), enabled: allowed });
  const download = useMutation({ mutationFn: async () => saveFile((await api.download("/api/v1/compliance/controlled-stock/export", { query, accept: "text/csv" })).blob, "controlled-stock.csv") });
  if (!allowed) return <Callout tone="warning">You don&rsquo;t have permission to see the controlled stock register.</Callout>;
  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="Compliance" title="Controlled stock register" description="Every movement of restricted medicines with the balance, from the stock ledger. Quantities are in stock units." />
      <div className="grid gap-3 sm:grid-cols-3">
        <Field label="From" hint="Empty means the last 30 days.">
          <DatePicker value={from} onChange={setFrom} max={to || undefined} />
        </Field>
        <Field label="To">
          <DatePicker value={to} onChange={setTo} min={from || undefined} />
        </Field>
        <Field label="Schedule">
          <Select value={schedule} onValueChange={setSchedule} options={[{ value: ALL, label: "All restricted" }, ...(data.data?.schedules ?? []).map((v) => ({ value: v, label: `Schedule ${v}` }))]} />
        </Field>
      </div>
      <div>
        <Button size="sm" loading={download.isPending} disabled={!data.data?.items?.length} onClick={() => download.mutate()} data-nav="export">
          Download CSV
        </Button>
      </div>
      {data.isError && <Callout tone="critical">{problemMessage(data.error, "Couldn't load the register.")}</Callout>}
      {download.isError && <Callout tone="critical">{problemMessage(download.error, "Couldn't make the file.")}</Callout>}
      {data.data?.truncated && <Callout tone="warning">Only the first rows are shown. Choose a shorter date range.</Callout>}
      <DataTable
        label="Controlled stock"
        rows={(data.data?.items ?? []).map((r, n) => ({ ...r, n }))}
        getKey={(r) => String(r.n)}
        loading={data.isPending}
        emptyTitle="No movements of restricted medicines in these dates."
        columns={[
          { key: "date", header: "Date", cell: (r) => (r.date ? formatDate(r.date) : "") },
          { key: "item", header: "Medicine", cell: (r) => `${r.item ?? ""} (${r.schedule ?? ""})` },
          { key: "batch", header: "Batch", cell: (r) => r.batchNo },
          { key: "branch", header: "Branch", cell: (r) => r.branch },
          { key: "type", header: "Movement", cell: (r) => `${(r.type ?? "").replaceAll("_", " ").toLowerCase()} ${r.docNo ?? ""}` },
          { key: "in", header: "In", numeric: true, cell: (r) => r.inward },
          { key: "out", header: "Out", numeric: true, cell: (r) => r.outward },
          { key: "balance", header: "Balance", numeric: true, cell: (r) => r.balance },
        ]}
      />
    </div>
  );
}
