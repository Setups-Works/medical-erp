"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { CustomFieldValue } from "@marunthagam/api-client";
import { Button, Callout, Card, DatePicker, Field, Input, Select } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useCustomFieldValues, useSaveCustomFieldValues } from "../queries";

/** The business's custom fields of one record, with its saved values; shown on the record's own screen. Renders nothing when the business has defined none for this kind of record. */
export function CustomFieldsCard({ target, recordId }: { target: string; recordId: string }) {
  const permissions = usePermissions();
  const canView = permissions.has("customfield.field.view");
  const query = useCustomFieldValues(target, recordId, canView);
  if (!canView || !query.data || (query.data.fields ?? []).length === 0) return null;
  return <FieldsForm key={JSON.stringify(query.data.fields?.map((f) => f.value))} target={target} recordId={recordId} fields={query.data.fields ?? []} locked={query.data.locked ?? false} canEdit={permissions.has("customfield.value.edit")} />;
}

function FieldsForm({ target, recordId, fields, locked, canEdit }: { target: string; recordId: string; fields: CustomFieldValue[]; locked: boolean; canEdit: boolean }) {
  const save = useSaveCustomFieldValues();
  const [values, setValues] = useState<Record<string, string>>(Object.fromEntries(fields.map((f) => [f.fieldId ?? "", f.value ?? ""])));
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const editable = canEdit && !locked;
  const submit = () => {
    const found: Record<string, string> = {};
    fields.forEach((f) => { if (f.required && !(values[f.fieldId ?? ""] ?? "").trim()) found[f.fieldId ?? ""] = `${f.label} is required.`; });
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setError(null);
    save.mutate({ target, recordId, values }, { onSuccess: () => toast.success("Saved."), onError: (e) => setError(problemMessage(e, "Couldn’t save. Try again.")) });
  };
  return (
    <Card className="flex flex-col gap-3" data-testid="cf-card">
      <h2 className="text-[13.5px] font-medium text-ink">Extra fields</h2>
      {locked && <Callout tone="info">This document is posted, so these fields can no longer change.</Callout>}
      {error && <Callout tone="critical" data-testid="cf-card-error">{error}</Callout>}
      {fields.map((f) => {
        const id = f.fieldId ?? "";
        const set = (v: string) => setValues((cur) => ({ ...cur, [id]: v }));
        return (
          <Field key={id} label={`${f.label}${f.required ? " *" : ""}`} error={errors[id]}>
            {f.type === "LIST" ? <Select value={values[id] || undefined} onValueChange={set} disabled={!editable} options={(f.options ?? []).map((o) => ({ value: o, label: o }))} placeholder="Choose" />
              : f.type === "DATE" ? <DatePicker value={values[id] ?? ""} onChange={set} disabled={!editable} />
              : <Input value={values[id] ?? ""} onChange={(e) => set(e.target.value)} inputMode={f.type === "NUMBER" ? "decimal" : undefined} disabled={!editable} data-testid={`cf-value-${f.key}`} />}
          </Field>
        );
      })}
      {editable && <div><Button onClick={submit} loading={save.isPending} data-testid="cf-card-save">Save extra fields</Button></div>}
    </Card>
  );
}
