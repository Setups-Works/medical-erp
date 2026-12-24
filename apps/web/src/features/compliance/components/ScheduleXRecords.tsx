"use client";

import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Badge, Button, Callout, DataTable, Field, Input, formatDate } from "@marunthagam/ui";
import { scheduleXCopyForm } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";

/** CMP-02: duplicate prescription copies and Schedule X receipts. */
export function ScheduleXRecords() {
  const manage = usePermissions().has("compliance.register.manage");
  const qc = useQueryClient();
  const [reference, setReference] = useState("");
  const data = useQuery({ queryKey: keys.scheduleX, queryFn: () => api.get("/api/v1/compliance/schedule-x") });
  const keep = useMutation({
    mutationFn: (v: { prescriptionId: string; fileReference: string }) => api.post("/api/v1/compliance/schedule-x/copies", { body: v }),
    onSuccess: (result) => qc.setQueryData(keys.scheduleX, result),
  });
  const parsed = scheduleXCopyForm.safeParse({ fileReference: reference });
  return (
    <div className="flex flex-col gap-3 print:hidden" data-testid="schedule-x">
      <h2 className="text-[14px] font-medium text-ink">Duplicate prescription copies</h2>
      {(data.data?.missing ?? 0) > 0 && <Callout tone="warning">{data.data?.missing} Schedule X prescriptions have no retained copy recorded.</Callout>}
      {data.isError && <Callout tone="critical">{problemMessage(data.error, "Couldn't load the Schedule X records.")}</Callout>}
      {keep.isError && <Callout tone="critical">{problemMessage(keep.error, "Couldn't record the copy.")}</Callout>}
      {manage && (
        <Field label="Where the duplicate copy is filed (then press Record copy)">
          <Input maxLength={80} value={reference} onChange={(e) => setReference(e.target.value)} />
        </Field>
      )}
      <DataTable
        label="Retained copies"
        rows={data.data?.copies ?? []}
        getKey={(r) => r.prescriptionId ?? ""}
        loading={data.isPending}
        emptyTitle="No Schedule X prescriptions yet."
        columns={[
          { key: "date", header: "Date", cell: (r) => (r.rxDate ? formatDate(r.rxDate) : "") },
          { key: "rx", header: "Rx number", cell: (r) => r.rxNumber },
          { key: "doctor", header: "Prescriber", cell: (r) => r.doctorName },
          {
            key: "copy",
            header: "Duplicate copy",
            cell: (r) =>
              r.fileReference ? (
                <Badge tint="green">
                  {r.fileReference} · keep until {r.retainUntil ? formatDate(r.retainUntil) : ""}
                </Badge>
              ) : manage ? (
                <Button size="sm" variant="ghost" disabled={!parsed.success} onClick={() => keep.mutate({ prescriptionId: r.prescriptionId ?? "", fileReference: reference.trim() })}>
                  Record copy
                </Button>
              ) : (
                <Badge tint="red">Not recorded</Badge>
              ),
          },
        ]}
      />
      <h2 className="text-[14px] font-medium text-ink">Schedule X receipts</h2>
      <DataTable
        label="Receipts"
        rows={(data.data?.receipts ?? []).map((r, n) => ({ ...r, n }))}
        getKey={(r) => String(r.n)}
        loading={data.isPending}
        emptyTitle="No Schedule X purchases yet."
        columns={[
          { key: "date", header: "Received", cell: (r) => (r.date ? formatDate(r.date) : "") },
          { key: "supplier", header: "Supplier", cell: (r) => r.supplier },
          { key: "invoice", header: "Invoice", cell: (r) => r.invoiceNumber },
          { key: "drug", header: "Drug", cell: (r) => r.drugName },
          { key: "batch", header: "Batch", cell: (r) => r.batchNo },
          { key: "qty", header: "Quantity", numeric: true, cell: (r) => r.quantity },
        ]}
      />
    </div>
  );
}
