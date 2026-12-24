"use client";

import { useState } from "react";
import { useMutation, useQuery } from "@tanstack/react-query";
import { Button, Callout, DataTable, DatePicker, Field, PageHeader, formatDate } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { indiaToday } from "@/features/platform/utils";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";

/** /compliance/audit (CMP-11): compliance activity and the inspection pack. */
export function RegulatoryAuditScreen() {
  const allowed = usePermissions().has("compliance.audit.view");
  const [from, setFrom] = useState(() => `${indiaToday().slice(0, 8)}01`);
  const [to, setTo] = useState(() => indiaToday());
  const valid = Boolean(from && to && from <= to);
  const list = useQuery({ queryKey: keys.complianceActivity(from, to), queryFn: () => api.get("/api/v1/compliance/audit", { query: { from, to } }), enabled: allowed && valid });
  const pack = useMutation({
    mutationFn: async () => {
      const res = await api.download("/api/v1/compliance/audit/pack", { query: { from, to }, accept: "application/zip, application/problem+json;q=0.9" });
      const url = URL.createObjectURL(res.blob);
      const link = document.createElement("a");
      link.href = url;
      link.download = `inspection-pack-${to}.zip`;
      link.click();
      URL.revokeObjectURL(url);
    },
  });
  if (!allowed) return <Callout tone="warning">You don&rsquo;t have permission to open the regulatory audit.</Callout>;
  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="Compliance" title="Regulatory audit" description="What changed on licences, prescriptions and restricted medicines, and the pack to hand an inspector." />
      <div className="grid gap-3 sm:grid-cols-3">
        <Field label="From">
          <DatePicker value={from} onChange={setFrom} />
        </Field>
        <Field label="To" error={valid ? undefined : "Choose a date on or after the first one."}>
          <DatePicker value={to} onChange={setTo} />
        </Field>
        <div className="self-end">
          <Button size="sm" loading={pack.isPending} disabled={!valid} onClick={() => pack.mutate()}>
            Download inspection pack
          </Button>
        </div>
      </div>
      {list.isError && <Callout tone="critical">{problemMessage(list.error, "Couldn't load the activity.")}</Callout>}
      {pack.isError && <Callout tone="critical">{problemMessage(pack.error, "Couldn't make the pack.")}</Callout>}
      <DataTable
        label="Compliance activity"
        rows={(list.data?.items ?? []).map((r, n) => ({ ...r, n }))}
        getKey={(r) => String(r.n)}
        loading={list.isLoading}
        emptyTitle="Nothing happened in this period."
        columns={[
          { key: "at", header: "Date", cell: (r) => (r.at ? formatDate(r.at) : "") },
          { key: "who", header: "Who", cell: (r) => r.user ?? "System" },
          { key: "what", header: "What happened", cell: (r) => r.summary },
        ]}
      />
    </div>
  );
}
