"use client";

import Link from "next/link";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Badge, Button, Callout, Card, DataTable, DatePicker, Field, Input, PageHeader, Select, formatDate, formatMoney } from "@marunthagam/ui";
import { gstFilingForm, type GstFilingValues } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { applyApiError, problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { GstPeriodBar, useGstPeriod } from "./GstPeriod";

const LINKS = [
  ["/gst/gstr-1/", "GSTR-1"],
  ["/gst/gstr-3b/", "GSTR-3B"],
  ["/gst/itc/", "Input tax credit"],
  ["/gst/reconciliation/", "Reconciliation"],
  ["/gst/hsn-summary/", "HSN summary"],
  ["/gst/rcm/", "Reverse charge"],
  ["/gst/ims/", "Invoice management"],
  ["/gst/gstr-9/", "GSTR-9"],
] as const;

/** /gst (ACX-09, RPT-08): output tax, credit, what is payable and what has been filed. */
export function GstSummaryScreen() {
  const permissions = usePermissions();
  const allowed = permissions.has("taxation.report.view");
  const state = useGstPeriod();
  const summary = useQuery({ queryKey: keys.gstReturns("summary", state.period, state.companyId), queryFn: () => api.get("/api/v1/gst/returns/summary", { query: state.query }), enabled: allowed });
  if (!allowed) return <Callout tone="warning">You don&rsquo;t have permission to see GST returns.</Callout>;
  const current = summary.data?.months?.[0];
  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="GST & Compliance" title="GST summary" description="From your posted bills and purchases. Marunthagam prepares returns; you file them on the GST portal." />
      <nav className="flex flex-wrap gap-3" aria-label="GST pages">
        {LINKS.map(([href, label]) => (
          <Link key={href} href={href} className="text-[13px] font-medium text-ink underline">
            {label}
          </Link>
        ))}
      </nav>
      <GstPeriodBar state={state} companies={summary.data?.companies} selected={summary.data?.companyId} />
      {summary.isError && <Callout tone="critical">{problemMessage(summary.error, "Couldn't load the GST summary.")}</Callout>}
      {current && (
        <div className="grid gap-3 sm:grid-cols-3">
          {[
            ["Output tax", current.outputTax],
            ["Input tax credit", current.inputCredit],
            ["Payable in cash", current.cashPayable],
          ].map(([label, value]) => (
            <Card key={label} className="p-4">
              <p className="text-[12.5px] text-ink-3">{label}</p>
              <p className="text-[20px] font-semibold text-ink">{formatMoney(value ?? "0")}</p>
            </Card>
          ))}
        </div>
      )}
      <DataTable
        label="Months"
        rows={summary.data?.months ?? []}
        getKey={(r) => r.period ?? ""}
        loading={summary.isPending}
        emptyTitle="Nothing to show."
        columns={[
          { key: "period", header: "Month", cell: (r) => r.period },
          { key: "output", header: "Output tax", numeric: true, cell: (r) => formatMoney(r.outputTax ?? "0") },
          { key: "credit", header: "Credit", numeric: true, cell: (r) => formatMoney(r.inputCredit ?? "0") },
          { key: "cash", header: "Payable", numeric: true, cell: (r) => formatMoney(r.cashPayable ?? "0") },
          { key: "gstr1", header: "GSTR-1", cell: (r) => (r.gstr1Filed ? <Badge tint="green">Filed {formatDate(r.gstr1Filed)}</Badge> : <Badge>Not recorded</Badge>) },
          { key: "gstr3b", header: "GSTR-3B", cell: (r) => (r.gstr3bFiled ? <Badge tint="green">Filed {formatDate(r.gstr3bFiled)}</Badge> : <Badge>Not recorded</Badge>) },
        ]}
      />
      {permissions.has("taxation.return.manage") && <FilingForm period={state.period} companyId={summary.data?.companyId} />}
    </div>
  );
}

function FilingForm({ period, companyId }: { period: string; companyId?: string }) {
  const qc = useQueryClient();
  const [error, setError] = useState<string | null>(null);
  const form = useForm<GstFilingValues>({ resolver: zodResolver(gstFilingForm), defaultValues: { returnType: "GSTR1", filedOn: "", arn: "" } });
  const save = useMutation({
    mutationFn: (v: GstFilingValues) => api.post("/api/v1/gst/returns/filings", { body: { companyId, period, returnType: v.returnType, filedOn: v.filedOn, arn: v.arn || undefined } }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["gst", "returns"] }),
  });
  const errors = form.formState.errors;
  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      await save.mutateAsync(v);
      form.reset();
    } catch (e) {
      setError(applyApiError(e, form.setError));
    }
  });
  return (
    <Card className="p-4">
      <form noValidate onSubmit={submit} className="grid gap-3 sm:grid-cols-3" data-testid="filing-form">
        <h2 className="text-[14px] font-medium text-ink sm:col-span-3">Record a filing for {period}</h2>
        {error && <Callout tone="critical">{error}</Callout>}
        <Field label="Return" error={errors.returnType?.message}>
          <Controller control={form.control} name="returnType" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={[{ value: "GSTR1", label: "GSTR-1" }, { value: "GSTR3B", label: "GSTR-3B" }]} />} />
        </Field>
        <Field label="Filed on" error={errors.filedOn?.message}>
          <Controller control={form.control} name="filedOn" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} />} />
        </Field>
        <Field label="ARN" error={errors.arn?.message}>
          <Input maxLength={20} {...form.register("arn")} />
        </Field>
        <div>
          <Button type="submit" size="sm" loading={save.isPending}>
            Save filing
          </Button>
        </div>
      </form>
    </Card>
  );
}
