"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { SmsTemplateView } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, Field, Input, Select, Textarea } from "@marunthagam/ui";
import { smsTemplateForm, smsVariableCount } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { problemMessage } from "@/lib/problem";
import { useSaveSmsTemplate } from "../queries";

type Option = { code?: string; label?: string };

/** Registers or changes a DLT template: the text exactly as approved, {#var#} where a value goes, its DLT id and category. One live template per purpose. */
export function SmsTemplateSheet({ target, purposes, categories, bodyMax, variableMax, onClose }: { target: SmsTemplateView | "new" | null; purposes: Option[]; categories: Option[]; bodyMax: number; variableMax: number; onClose: () => void }) {
  return (
    <FormSheet open={target !== null} title={target === "new" ? "Register a template" : "Change the template"} onClose={onClose}>
      {target !== null && <TemplateForm target={target} purposes={purposes} categories={categories} bodyMax={bodyMax} variableMax={variableMax} onDone={onClose} />}
    </FormSheet>
  );
}

function TemplateForm({ target, purposes, categories, bodyMax, variableMax, onDone }: { target: SmsTemplateView | "new"; purposes: Option[]; categories: Option[]; bodyMax: number; variableMax: number; onDone: () => void }) {
  const save = useSaveSmsTemplate();
  const t = target === "new" ? null : target;
  const [purpose, setPurpose] = useState(t?.purpose ?? "");
  const [category, setCategory] = useState(t?.category ?? "");
  const [name, setName] = useState(t?.name ?? "");
  const [dltTemplateId, setDlt] = useState(t?.dltTemplateId ?? "");
  const [body, setBody] = useState(t?.body ?? "");
  const [active, setActive] = useState(t?.active ?? true);
  const [error, setError] = useState<string | null>(null);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const submit = () => {
    const found: Record<string, string> = {};
    const check = smsTemplateForm(bodyMax).safeParse({ purpose, category, name, dltTemplateId, body, active });
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = i.message; });
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setError(null);
    save.mutate({ id: t?.id, version: t?.version, body: { purpose, category, name: name.trim(), dltTemplateId: dltTemplateId.trim(), body: body.trim(), active } }, { onSuccess: () => { toast.success("Template saved."); onDone(); }, onError: (e) => setError(problemMessage(e, "Couldn’t save the template.")) });
  };
  return (
    <div className="flex flex-col gap-4" data-testid="sms-template-form">
      {error && <Callout tone="critical" data-testid="sms-template-error">{error}</Callout>}
      <Field label="What it is for" error={errors.purpose} required><Select value={purpose} onValueChange={setPurpose} options={purposes.map((o) => ({ value: o.code ?? "", label: o.label ?? "" }))} placeholder="Choose" data-testid="sms-purpose" /></Field>
      <Field label="Name" error={errors.name} required><Input value={name} onChange={(e) => setName(e.target.value)} maxLength={60} data-testid="sms-template-name" /></Field>
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="DLT template id" error={errors.dltTemplateId} required><Input inputMode="numeric" value={dltTemplateId} onChange={(e) => setDlt(e.target.value)} maxLength={25} data-testid="sms-template-dlt" /></Field>
        <Field label="DLT category" error={errors.category} required><Select value={category} onValueChange={setCategory} options={categories.map((o) => ({ value: o.code ?? "", label: o.label ?? "" }))} placeholder="Choose" data-testid="sms-category" /></Field>
      </div>
      <Field label="Approved text" error={errors.body} required hint={`Use {#var#} where a value goes (each value up to ${variableMax} characters). ${smsVariableCount(body)} variable${smsVariableCount(body) === 1 ? "" : "s"} so far.`}>
        <Textarea value={body} onChange={(e) => setBody(e.target.value)} maxLength={bodyMax} rows={4} data-testid="sms-template-body" />
      </Field>
      <label className="flex items-center gap-3 text-[13.5px] text-ink"><Checkbox checked={active} onChange={(e) => setActive(e.target.checked)} aria-label="Live" data-testid="sms-template-active" />Live (used for sending)</label>
      <div className="flex justify-end"><Button onClick={submit} loading={save.isPending} data-testid="sms-template-save">Save template</Button></div>
    </div>
  );
}
