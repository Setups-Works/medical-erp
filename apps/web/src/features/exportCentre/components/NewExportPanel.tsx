"use client";

import { useState } from "react";
import { toast } from "sonner";
import { Badge, Button, Callout, DatePicker, Field, Input, Segmented, Select } from "@marunthagam/ui";
import { exportRequestForm } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import { useCreateExport, useExportOptions } from "../queries";
import { CLASS_TINT, PARAM_LABEL } from "../utils";

const FULL = "__FULL__";

/**
 * Ask for an export (ADM-07): pick a report or master (or everything the person may see), the format and the filters that source takes. The data's class (SEC-11) is shown, and restricted data says it
 * will wait for approval. The id is made once per ask, so a double click or a retry makes one job.
 */
export function NewExportPanel({ onAsked }: { onAsked: () => void }) {
  const options = useExportOptions();
  const create = useCreateExport();
  const [sourceCode, setSource] = useState("");
  const [format, setFormat] = useState("CSV");
  const [values, setValues] = useState<Record<string, string>>({});
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const [id, setId] = useState(() => crypto.randomUUID());
  const o = options.data;
  const sources = (o?.sources ?? []).filter((s) => s.allowed);
  const picked = sourceCode === FULL ? undefined : sources.find((s) => s.code === sourceCode);
  const full = sourceCode === FULL;
  const params = picked?.params ?? [];
  const cls = full ? (o?.classes ?? []).filter((c) => c.approvalRequired).length > 0 : false;
  const set = (key: string, v: string) => setValues((cur) => ({ ...cur, [key]: v }));
  const effectiveFormat = full ? "XLSX" : format;

  const submit = () => {
    const found: Record<string, string> = {};
    if (!sourceCode) found.sourceCode = "Choose what to export.";
    const check = exportRequestForm.safeParse({ format: effectiveFormat, from: values.from ?? "", to: values.to ?? "", asOf: values.asOf ?? "", q: values.q ?? "" });
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = i.message; });
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setError(null);
    const filters: Record<string, string> = {};
    for (const p of params) if (values[p]?.trim()) filters[p] = values[p].trim();
    create.mutate({ id, sourceCode: full ? undefined : sourceCode, format: effectiveFormat, filters }, {
      onSuccess: (job) => {
        if (job.status === "FAILED") { setError(job.message ?? "The export could not be made."); setId(crypto.randomUUID()); return; }
        toast.success(job.status === "PENDING_APPROVAL" ? "Sent for approval. You can run it once it is approved." : "Your file is ready.");
        setId(crypto.randomUUID());
        onAsked();
      },
      onError: (e) => setError(problemMessage(e, "Couldn’t start the export. Try again.")),
    });
  };

  if (options.isError) return <Callout tone="critical">{problemMessage(options.error, "Couldn’t load the export options.")}</Callout>;
  return (
    <div className="flex max-w-xl flex-col gap-4" data-testid="export-new">
      {error && <Callout tone="critical" data-testid="export-error">{error}</Callout>}
      <Field label="What to export" error={errors.sourceCode} required>
        <Select value={sourceCode} onValueChange={(v) => { setSource(v); setValues({}); }} placeholder="Choose a report or master"
          options={[...sources.map((s) => ({ value: s.code ?? "", label: `${s.group}: ${s.label}` })), ...(o?.canFull ? [{ value: FULL, label: "Everything I may see (one Excel file)" }] : [])]} data-testid="export-source" />
      </Field>
      {(picked || full) && (
        <p className="flex flex-wrap items-center gap-2 text-[12.5px] text-ink-3" data-testid="export-class">
          Data class:
          <Badge tint={CLASS_TINT[picked?.dataClass ?? "RESTRICTED_FINANCIAL"]}>{full ? "The highest of what is included" : o?.classes?.find((c) => c.code === picked?.dataClass)?.label}</Badge>
        </p>
      )}
      {(picked?.approvalNeeded || (full && cls && !o?.canManage)) && (
        <Callout tone="warning" data-testid="export-approval-note">This has restricted data. It waits for a manager&rsquo;s approval in the approval inbox, and you run it once it is approved.</Callout>
      )}
      <Field label="Format" required error={errors.format}>
        <Segmented aria-label="Format" value={effectiveFormat} onValueChange={setFormat} options={(o?.formats ?? []).map((f) => ({ value: f.code ?? "", label: f.label ?? "", disabled: full && f.code !== "XLSX" }))} />
      </Field>
      {params.filter((p) => p === "from" || p === "to" || p === "asOf").map((p) => (
        <Field key={p} label={PARAM_LABEL[p] ?? p} optional error={errors[p === "asOf" ? "asOf" : p]}>
          <DatePicker value={values[p] ?? ""} onChange={(v) => set(p, v)} placeholder={p === "asOf" ? "Today" : p === "from" ? "Last 30 days" : "Today"} />
        </Field>
      ))}
      {params.includes("q") && <Field label="Search" optional error={errors.q}><Input value={values.q ?? ""} onChange={(e) => set("q", e.target.value)} maxLength={100} data-testid="export-q" /></Field>}
      <div><Button onClick={submit} loading={create.isPending} data-testid="export-submit">Export</Button></div>
    </div>
  );
}
