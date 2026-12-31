"use client";

import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { Complaint, ComplaintType } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, DataTable, DatePicker, Field, Input, PageHeader, Select, formatDate } from "@marunthagam/ui";
import { complaintForm, type ComplaintValues } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { applyApiError, problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { CustomerPick, type PickedCustomer } from "./CustomerPick";

const STATUS = [
  { value: "OPEN", label: "Open" },
  { value: "IN_PROGRESS", label: "In progress" },
  { value: "RESOLVED", label: "Resolved" },
];
const EMPTY: ComplaintValues = { typeCode: "", complainant: "", billNo: "", details: "", status: "OPEN", ownerName: "", dueDate: "", resolution: "" };

/** /crm/complaints (CRM-02): what went wrong, who is dealing with it and how it ended. */
export function ComplaintsScreen() {
  const manage = usePermissions().has("crm.complaint.manage");
  const book = useQuery({ queryKey: keys.complaints, queryFn: () => api.get("/api/v1/crm/complaints") });
  const [selected, setSelected] = useState<Complaint | null>(null);
  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="CRM" title="Complaints" description="Complaints from customers and retailers, with who is handling each one." />
      {book.isError && <Callout tone="critical">{problemMessage(book.error, "Couldn't load the complaints.")}</Callout>}
      {manage && book.data && <ComplaintForm key={`${selected?.id ?? "new"}-${selected?.version ?? 0}`} complaint={selected} types={book.data.types ?? []} onDone={() => setSelected(null)} />}
      <DataTable
        label="Complaints"
        rows={book.data?.items ?? []}
        getKey={(r) => r.id ?? ""}
        loading={book.isPending}
        emptyTitle="No complaints logged."
        columns={[
          { key: "no", header: "No.", numeric: true, cell: (r) => r.number },
          { key: "who", header: "From", cell: (r) => r.complainant },
          { key: "what", header: "What", cell: (r) => `${r.typeLabel}${r.billNo ? ` · bill ${r.billNo}` : ""}` },
          { key: "owner", header: "Owner", cell: (r) => r.ownerName ?? "" },
          { key: "due", header: "Due", cell: (r) => (r.dueDate ? formatDate(r.dueDate) : "") },
          { key: "status", header: "Status", cell: (r) => <Badge tint={r.status === "RESOLVED" ? "green" : undefined}>{STATUS.find((s) => s.value === r.status)?.label}</Badge> },
          {
            key: "open",
            header: "",
            cell: (r) =>
              manage ? (
                <Button size="sm" variant="ghost" onClick={() => setSelected(r)}>
                  Edit
                </Button>
              ) : null,
          },
        ]}
      />
    </div>
  );
}

function ComplaintForm({ complaint, types, onDone }: { complaint: Complaint | null; types: ComplaintType[]; onDone: () => void }) {
  const qc = useQueryClient();
  const [error, setError] = useState<string | null>(null);
  const [newId, setNewId] = useState(() => crypto.randomUUID());
  const [customer, setCustomer] = useState<PickedCustomer | null>(complaint?.partyId ? { id: complaint.partyId, name: complaint.complainant ?? "" } : null);
  const form = useForm<ComplaintValues>({
    resolver: zodResolver(complaintForm),
    defaultValues: complaint
      ? { typeCode: complaint.typeCode ?? "", complainant: complaint.complainant ?? "", billNo: complaint.billNo ?? "", details: complaint.details ?? "", status: (complaint.status ?? "OPEN") as ComplaintValues["status"], ownerName: complaint.ownerName ?? "", dueDate: complaint.dueDate ?? "", resolution: complaint.resolution ?? "" }
      : EMPTY,
  });
  const save = useMutation({
    mutationFn: (v: ComplaintValues) =>
      api.post("/api/v1/crm/complaints", {
        body: { ...v, id: complaint?.id ?? newId, partyId: customer?.id, billNo: v.billNo || undefined, ownerName: v.ownerName || undefined, dueDate: v.dueDate || undefined, resolution: v.resolution || undefined, version: complaint?.version ?? -1 },
      }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.complaints }),
  });
  const errors = form.formState.errors;
  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      await save.mutateAsync(v);
      setNewId(crypto.randomUUID());
      setCustomer(null);
      form.reset(EMPTY);
      onDone();
    } catch (e) {
      setError(applyApiError(e, form.setError));
    }
  });
  return (
    <Card className="flex flex-col gap-3 p-4">
      <CustomerPick
        picked={customer}
        onPick={(c) => {
          setCustomer(c);
          if (c) form.setValue("complainant", c.name);
        }}
      />
      <form noValidate onSubmit={submit} className="grid gap-3 sm:grid-cols-3" data-testid="complaint-form">
        {error && <Callout tone="critical">{error}</Callout>}
        <Field label="From (customer or retailer)" error={errors.complainant?.message}>
          <Input maxLength={200} {...form.register("complainant")} />
        </Field>
        <Field label="What went wrong" error={errors.typeCode?.message}>
          <Controller control={form.control} name="typeCode" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} placeholder="Choose" options={types.map((t) => ({ value: t.code ?? "", label: t.label ?? "" }))} />} />
        </Field>
        <Field label="Bill number (optional)" error={errors.billNo?.message}>
          <Input maxLength={40} {...form.register("billNo")} />
        </Field>
        <Field label="Details" error={errors.details?.message} className="sm:col-span-3">
          <Input maxLength={1000} {...form.register("details")} />
        </Field>
        <Field label="Status">
          <Controller control={form.control} name="status" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={STATUS} />} />
        </Field>
        <Field label="Handled by" error={errors.ownerName?.message}>
          <Input maxLength={100} {...form.register("ownerName")} />
        </Field>
        <Field label="Due date">
          <Controller control={form.control} name="dueDate" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} />} />
        </Field>
        <Field label="Resolution" error={errors.resolution?.message} className="sm:col-span-3">
          <Input maxLength={1000} {...form.register("resolution")} />
        </Field>
        <div className="flex gap-2">
          <Button type="submit" size="sm" loading={save.isPending}>
            {complaint ? "Save changes" : "Log complaint"}
          </Button>
          {complaint && (
            <Button type="button" size="sm" variant="ghost" onClick={onDone}>
              Cancel
            </Button>
          )}
        </div>
      </form>
    </Card>
  );
}
