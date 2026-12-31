"use client";

import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Badge, Button, Callout, Card, Checkbox, DataTable, DatePicker, Field, Input, PageHeader, Select, formatDate, formatMoney } from "@marunthagam/ui";
import { rcmForm, type RcmValues } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { applyApiError, problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { GstPeriodBar, useGstPeriod } from "./GstPeriod";

const EMPTY: RcmValues = { branchId: "", docDate: "", supplierName: "", supplierGstin: "", description: "", hsnSac: "", interState: false, taxable: "", gstRate: "" };
const TEXT = [
  ["supplierName", "Supplier", 200],
  ["supplierGstin", "Supplier GSTIN (if registered)", 15],
  ["description", "What was supplied", 200],
  ["hsnSac", "HSN or SAC", 8],
  ["taxable", "Taxable value", 15],
  ["gstRate", "GST rate %", 7],
] as const;

/** /gst/rcm (GST-12): reverse-charge self-invoices and the tax they create. */
export function RcmScreen() {
  const permissions = usePermissions();
  const allowed = permissions.has("taxation.report.view");
  const state = useGstPeriod();
  const qc = useQueryClient();
  const [reason, setReason] = useState("");
  const data = useQuery({ queryKey: keys.gstReturns("rcm", state.period, state.companyId), queryFn: () => api.get("/api/v1/gst/rcm", { query: state.query }), enabled: allowed });
  const cancel = useMutation({
    mutationFn: (id: string) => api.post("/api/v1/gst/rcm/{id}/cancel", { params: { id }, body: { reason: reason.trim() } }),
    onSuccess: () => {
      setReason("");
      return qc.invalidateQueries({ queryKey: ["gst", "returns"] });
    },
  });
  if (!allowed) return <Callout tone="warning">You don&rsquo;t have permission to see GST returns.</Callout>;
  const manage = permissions.has("taxation.return.manage");
  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="GST & Compliance" title="Reverse charge" description="You decide which purchases are under reverse charge. Raise the self-invoice within 30 days of receiving the supply." />
      <GstPeriodBar state={state} companies={data.data?.companies} selected={data.data?.companyId} />
      {data.isError && <Callout tone="critical">{problemMessage(data.error, "Couldn't load reverse charge.")}</Callout>}
      {cancel.isError && <Callout tone="critical">{problemMessage(cancel.error, "Couldn't cancel it.")}</Callout>}
      {data.data && (
        <p className="text-[13px] text-ink">
          Taxable {formatMoney(data.data.taxable ?? "0")} · tax payable {formatMoney(data.data.tax ?? "0")}
        </p>
      )}
      {manage && (
        <Field label="Reason for cancelling (then press Cancel on a self-invoice)">
          <Input maxLength={200} value={reason} onChange={(e) => setReason(e.target.value)} />
        </Field>
      )}
      <DataTable
        label="Self-invoices"
        rows={data.data?.items ?? []}
        getKey={(r) => r.id ?? ""}
        loading={data.isPending}
        emptyTitle="No self-invoices this month."
        columns={[
          { key: "no", header: "Self-invoice", cell: (r) => r.docNo },
          { key: "date", header: "Date", cell: (r) => (r.docDate ? formatDate(r.docDate) : "") },
          { key: "supplier", header: "Supplier", cell: (r) => r.supplierName },
          { key: "taxable", header: "Taxable", numeric: true, cell: (r) => formatMoney(r.taxable ?? "0") },
          { key: "cgst", header: "CGST", numeric: true, cell: (r) => formatMoney(r.cgst ?? "0") },
          { key: "sgst", header: "SGST", numeric: true, cell: (r) => formatMoney(r.sgst ?? "0") },
          { key: "igst", header: "IGST", numeric: true, cell: (r) => formatMoney(r.igst ?? "0") },
          {
            key: "status",
            header: "Status",
            cell: (r) =>
              r.status === "CANCELLED" ? (
                <Badge tint="red">Cancelled: {r.cancelReason}</Badge>
              ) : manage ? (
                <Button size="sm" variant="ghost" disabled={!reason.trim()} onClick={() => cancel.mutate(r.id ?? "")}>
                  Cancel
                </Button>
              ) : (
                <Badge tint="green">Posted</Badge>
              ),
          },
        ]}
      />
      {manage && <RcmForm branches={data.data?.branches ?? []} />}
    </div>
  );
}

function RcmForm({ branches }: { branches: { id?: string; name?: string }[] }) {
  const qc = useQueryClient();
  const [error, setError] = useState<string | null>(null);
  const [requestId, setRequestId] = useState(() => crypto.randomUUID());
  const form = useForm<RcmValues>({ resolver: zodResolver(rcmForm), defaultValues: EMPTY });
  const save = useMutation({
    mutationFn: (v: RcmValues) => api.post("/api/v1/gst/rcm", { body: { ...v, id: requestId, supplierGstin: v.supplierGstin || undefined } }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["gst", "returns"] }),
  });
  const errors = form.formState.errors;
  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      await save.mutateAsync(v);
      setRequestId(crypto.randomUUID());
      form.reset(EMPTY);
    } catch (e) {
      setError(applyApiError(e, form.setError));
    }
  });
  return (
    <Card className="p-4">
      <form noValidate onSubmit={submit} className="grid gap-3 sm:grid-cols-3" data-testid="rcm-form">
        <h2 className="text-[14px] font-medium text-ink sm:col-span-3">New self-invoice</h2>
        {error && <Callout tone="critical">{error}</Callout>}
        <Field label="Branch" error={errors.branchId?.message}>
          <Controller control={form.control} name="branchId" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} placeholder="Choose a branch" options={branches.map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))} />} />
        </Field>
        <Field label="Date" error={errors.docDate?.message}>
          <Controller control={form.control} name="docDate" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} />} />
        </Field>
        {TEXT.map(([name, label, max]) => (
          <Field key={name} label={label} error={errors[name]?.message}>
            <Input maxLength={max} {...form.register(name)} />
          </Field>
        ))}
        <Controller
          control={form.control}
          name="interState"
          render={({ field }) => (
            <label className="flex items-center gap-2 text-[13px] text-ink">
              <Checkbox checked={field.value} onChange={(e) => field.onChange(e.target.checked)} />
              Supplier is in another state (IGST)
            </label>
          )}
        />
        <div className="sm:col-span-3">
          <Button type="submit" size="sm" loading={save.isPending}>
            Post self-invoice
          </Button>
        </div>
      </form>
    </Card>
  );
}
