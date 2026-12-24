"use client";

import Link from "next/link";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { CustomerSegment } from "@marunthagam/api-client";
import { Button, Callout, Card, DataTable, Field, Input, PageHeader, formatDate, formatMoney } from "@marunthagam/ui";
import { segmentForm, type SegmentValues } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { applyApiError, problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";

const EMPTY: SegmentValues = { name: "", withinDays: "90", minBills: "", minSpend: "", inactiveDays: "", scheduleCode: "" };

const ruleText = (s: CustomerSegment) =>
  [
    s.minBills && `${s.minBills}+ bills`,
    s.minSpend && `spent ${formatMoney(s.minSpend)}+`,
    s.inactiveDays && `no bill for ${s.inactiveDays} days`,
    s.scheduleCode && `bought schedule ${s.scheduleCode}`,
  ]
    .filter(Boolean)
    .join(", ") + ` (last ${s.withinDays} days)`;

/** /crm/segments (CRM-10): groups of customers worked out from rules. */
export function SegmentsScreen() {
  const manage = usePermissions().has("crm.segment.manage");
  const list = useQuery({ queryKey: keys.segments, queryFn: () => api.get("/api/v1/crm/segments") });
  const [selected, setSelected] = useState<CustomerSegment | null>(null);
  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="CRM" title="Customer segments" description="Regulars, high spenders, lapsed customers and buyers of a medicine class. Walk-ins are not customers, so they are not counted." />
      {list.isError && <Callout tone="critical">{problemMessage(list.error, "Couldn't load the segments.")}</Callout>}
      {manage && <SegmentForm key={`${selected?.id ?? "new"}-${selected?.version ?? 0}`} segment={selected} onDone={() => setSelected(null)} />}
      <DataTable
        label="Segments"
        rows={list.data?.items ?? []}
        getKey={(r) => r.id ?? ""}
        loading={list.isPending}
        emptyTitle="No segments yet."
        columns={[
          { key: "name", header: "Name", cell: (r) => r.name },
          { key: "rules", header: "Rules", cell: (r) => ruleText(r) },
          {
            key: "open",
            header: "",
            cell: (r) => (
              <Button size="sm" variant="ghost" onClick={() => setSelected(r)}>
                Open
              </Button>
            ),
          },
        ]}
      />
      {selected && <Members segment={selected} />}
    </div>
  );
}

function SegmentForm({ segment, onDone }: { segment: CustomerSegment | null; onDone: () => void }) {
  const qc = useQueryClient();
  const [error, setError] = useState<string | null>(null);
  const [newId, setNewId] = useState(() => crypto.randomUUID());
  const form = useForm<SegmentValues>({
    resolver: zodResolver(segmentForm),
    defaultValues: segment
      ? { name: segment.name ?? "", withinDays: String(segment.withinDays), minBills: segment.minBills ? String(segment.minBills) : "", minSpend: segment.minSpend ?? "", inactiveDays: segment.inactiveDays ? String(segment.inactiveDays) : "", scheduleCode: segment.scheduleCode ?? "" }
      : EMPTY,
  });
  const save = useMutation({
    mutationFn: (v: SegmentValues) =>
      api.post("/api/v1/crm/segments", {
        body: { id: segment?.id ?? newId, name: v.name, withinDays: Number(v.withinDays), minBills: v.minBills ? Number(v.minBills) : undefined, minSpend: v.minSpend || undefined, inactiveDays: v.inactiveDays ? Number(v.inactiveDays) : undefined, scheduleCode: v.scheduleCode || undefined, active: true, version: segment?.version ?? -1 },
      }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.segments }),
  });
  const errors = form.formState.errors;
  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      await save.mutateAsync(v);
      setNewId(crypto.randomUUID());
      form.reset(EMPTY);
      onDone();
    } catch (e) {
      setError(applyApiError(e, form.setError));
    }
  });
  const field = (name: keyof SegmentValues, label: string, mode: "text" | "numeric" | "decimal" = "numeric") => (
    <Field label={label} error={errors[name]?.message}>
      <Input inputMode={mode} {...form.register(name)} />
    </Field>
  );
  return (
    <Card className="p-4">
      <form noValidate onSubmit={submit} className="grid gap-3 sm:grid-cols-3" data-testid="segment-form">
        {error && <Callout tone="critical">{error}</Callout>}
        {field("name", "Segment name", "text")}
        {field("withinDays", "Look back (days)")}
        {field("minBills", "At least this many bills")}
        {field("minSpend", "At least this much spent", "decimal")}
        {field("inactiveDays", "No bill for (days)")}
        {field("scheduleCode", "Bought drug schedule", "text")}
        <div className="flex gap-2">
          <Button type="submit" size="sm" loading={save.isPending}>
            {segment ? "Save changes" : "Add segment"}
          </Button>
          {segment && (
            <Button type="button" size="sm" variant="ghost" onClick={onDone}>
              Cancel
            </Button>
          )}
        </div>
      </form>
    </Card>
  );
}

function Members({ segment }: { segment: CustomerSegment }) {
  const id = segment.id ?? "";
  const members = useQuery({ queryKey: keys.segmentMembers(id), queryFn: () => api.get("/api/v1/crm/segments/{id}/members", { params: { id } }) });
  return (
    <section className="flex flex-col gap-2" data-testid="segment-members">
      <h2 className="text-[14px] font-medium text-ink">Customers in {segment.name}</h2>
      {members.isError && <Callout tone="critical">{problemMessage(members.error, "Couldn't load the customers.")}</Callout>}
      <DataTable
        label={`Customers in ${segment.name}`}
        rows={members.data?.items ?? []}
        getKey={(r) => r.id ?? ""}
        loading={members.isPending}
        emptyTitle="No customer matches these rules."
        columns={[
          { key: "name", header: "Customer", cell: (r) => <Link href={`/crm/customers/detail/?id=${r.id}`} className="underline">{r.name}</Link> },
          { key: "bills", header: "Bills", numeric: true, cell: (r) => r.bills },
          { key: "spend", header: "Spent", numeric: true, cell: (r) => formatMoney(r.spend ?? "0") },
          { key: "last", header: "Last bill", cell: (r) => (r.lastBill ? formatDate(r.lastBill) : "") },
        ]}
      />
    </section>
  );
}
