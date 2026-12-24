"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { CustomFieldDef, CustomFieldOptions } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, Field, Input, Select, Textarea } from "@marunthagam/ui";
import { customFieldForm } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { problemMessage } from "@/lib/problem";
import { useChangeCustomField, useCreateCustomField } from "../queries";

const TYPE_LABEL: Record<string, string> = { TEXT: "Text", NUMBER: "Number", DATE: "Date", LIST: "List of choices" };

/** New field or change one. A field's key, place and type are fixed once it exists; switching it off keeps what was saved. */
export function FieldSheet({ editing, options, onClose }: { editing: CustomFieldDef | "new" | null; options: CustomFieldOptions | undefined; onClose: () => void }) {
  return (
    <FormSheet open={editing !== null} title={editing === "new" ? "New custom field" : "Change custom field"} onClose={onClose}>
      {editing !== null && <FieldForm existing={editing === "new" ? null : editing} options={options} onDone={onClose} />}
    </FormSheet>
  );
}

function FieldForm({ existing, options, onDone }: { existing: CustomFieldDef | null; options: CustomFieldOptions | undefined; onDone: () => void }) {
  const create = useCreateCustomField();
  const change = useChangeCustomField();
  const [id] = useState(() => crypto.randomUUID());
  const [target, setTarget] = useState(existing?.target ?? "");
  const [key, setKey] = useState(existing?.key ?? "");
  const [label, setLabel] = useState(existing?.label ?? "");
  const [type, setType] = useState(existing?.type ?? "TEXT");
  const [choices, setChoices] = useState((existing?.options ?? []).join("\n"));
  const [required, setRequired] = useState(existing?.required ?? false);
  const [searchable, setSearchable] = useState(existing?.searchable ?? false);
  const [printable, setPrintable] = useState(existing?.printable ?? false);
  const [active, setActive] = useState(existing?.active ?? true);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const pending = create.isPending || change.isPending;
  const list = choices.split("\n").map((o) => o.trim()).filter(Boolean);

  const submit = () => {
    const check = customFieldForm.safeParse({ target, key, label, type, options: choices });
    const found: Record<string, string> = {};
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = found[String(i.path[0])] ?? i.message; });
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setError(null);
    const fail = (e: unknown) => setError(problemMessage(e, "Couldn’t save the field. Try again."));
    const ok = () => { toast.success("Saved."); onDone(); };
    if (existing) {
      change.mutate({ id: existing.id ?? "", version: existing.version ?? 0, body: { label: label.trim(), options: type === "LIST" ? list : undefined, required, searchable, printable, active } }, { onSuccess: ok, onError: fail });
    } else {
      create.mutate({ id, target, key: key.trim(), label: label.trim(), type, options: type === "LIST" ? list : undefined, required, searchable, printable }, { onSuccess: ok, onError: fail });
    }
  };
  return (
    <div className="flex flex-col gap-4" data-testid="cf-form">
      {error && <Callout tone="critical" data-testid="cf-error">{error}</Callout>}
      <Field label="Goes on" error={errors.target}><Select value={target} onValueChange={setTarget} disabled={existing !== null} options={(options?.targets ?? []).map((t) => ({ value: t.code ?? "", label: t.label ?? "" }))} placeholder="Choose where" /></Field>
      <Field label="Name" error={errors.label}><Input value={label} onChange={(e) => { setLabel(e.target.value); if (!existing && !key) setKey(""); }} data-testid="cf-label" /></Field>
      <Field label="Key" hint="Letters, digits and underscores. Can't be changed later." error={errors.key}><Input value={key} onChange={(e) => setKey(e.target.value)} disabled={existing !== null} data-testid="cf-key" /></Field>
      <Field label="Type" error={errors.type}><Select value={type} onValueChange={setType} disabled={existing !== null} options={(options?.types ?? []).map((t) => ({ value: t, label: TYPE_LABEL[t] ?? t }))} placeholder="Choose a type" /></Field>
      {type === "LIST" && <Field label="Choices" hint="One per line, 2 to 50." error={errors.options}><Textarea value={choices} onChange={(e) => setChoices(e.target.value)} rows={4} data-testid="cf-choices" /></Field>}
      <label className="flex items-center gap-2 text-[13.5px] text-ink-2"><Checkbox checked={required} onChange={(e) => setRequired(e.target.checked)} data-testid="cf-required" />Required: a record can't be saved without it</label>
      <label className="flex items-center gap-2 text-[13.5px] text-ink-2"><Checkbox checked={searchable} onChange={(e) => setSearchable(e.target.checked)} data-testid="cf-searchable" />Searchable</label>
      <label className="flex items-center gap-2 text-[13.5px] text-ink-2"><Checkbox checked={printable} onChange={(e) => setPrintable(e.target.checked)} data-testid="cf-printable" />Printable on documents</label>
      {existing && <label className="flex items-center gap-2 text-[13.5px] text-ink-2"><Checkbox checked={active} onChange={(e) => setActive(e.target.checked)} data-testid="cf-active" />Switched on</label>}
      <div className="flex gap-2"><Button onClick={submit} loading={pending} data-testid="cf-save">Save</Button><Button variant="ghost" onClick={onDone}>Cancel</Button></div>
    </div>
  );
}
