"use client";

import { useState } from "react";
import { Button, Card, DatePicker, Field, Input, Select } from "@marunthagam/ui";
import type { z } from "zod";
import { problemMessage } from "@/lib/problem";

export type FieldSpec = { key: string; label: string; type?: "date" | "decimal"; options?: { value: string; label: string }[] };

/** A small add form: the values are checked with the Zod schema, then sent with a client-made id that stays the same on a retry. */
export function RegisterForm({ title, fields, schema, submit, onSubmit }: {
  title: string;
  fields: FieldSpec[];
  schema: z.ZodType;
  submit: string;
  onSubmit: (values: Record<string, string>, id: string) => Promise<unknown>;
}) {
  const [values, setValues] = useState<Record<string, string>>({});
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [failure, setFailure] = useState("");
  const [busy, setBusy] = useState(false);
  const [id, setId] = useState("");
  const set = (key: string) => (value: string) => {
    setValues((v) => ({ ...v, [key]: value }));
    setId("");
  };
  async function send(e: React.FormEvent) {
    e.preventDefault();
    const check = schema.safeParse(Object.fromEntries(fields.map((f) => [f.key, values[f.key] ?? ""])));
    setErrors(check.success ? {} : Object.fromEntries(check.error.issues.map((i) => [String(i.path[0]), i.message])));
    if (!check.success) return;
    const request = id || crypto.randomUUID();
    setId(request);
    setBusy(true);
    setFailure("");
    try {
      await onSubmit(values, request);
      setValues({});
      setId("");
    } catch (error) {
      setFailure(problemMessage(error, "Couldn’t save it."));
    } finally {
      setBusy(false);
    }
  }
  return (
    <Card className="p-4">
      <form onSubmit={send} noValidate className="flex flex-col gap-3">
        <h2 className="text-[14px] font-medium text-ink">{title}</h2>
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
          {fields.map((f) => (
            <Field key={f.key} label={f.label} error={errors[f.key]}>
              {f.options ? (
                <Select value={values[f.key] ?? ""} onValueChange={set(f.key)} options={f.options} placeholder="Choose" />
              ) : f.type === "date" ? (
                <DatePicker value={values[f.key] ?? ""} onChange={set(f.key)} />
              ) : (
                <Input value={values[f.key] ?? ""} inputMode={f.type === "decimal" ? "decimal" : undefined} onChange={(e) => set(f.key)(e.target.value)} />
              )}
            </Field>
          ))}
        </div>
        {failure && <p role="alert" className="text-[12.5px] text-ink">{failure}</p>}
        <div>
          <Button type="submit" size="sm" loading={busy}>{submit}</Button>
        </div>
      </form>
    </Card>
  );
}
