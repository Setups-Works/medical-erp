"use client";

import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import type { GspConnection } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, Field, Input, formatDate } from "@marunthagam/ui";
import { formErrors, gspForm } from "@marunthagam/validation";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";

/** The business's GSP / IRP account (INT-01): connect, test, status and last error. */
export function GspCard() {
  const connection = useQuery({ queryKey: keys.gsp, queryFn: () => api.get("/api/v1/gst-provider") });
  const c = connection.data;
  return (
    <Card className="flex flex-col gap-2 p-4 sm:col-span-2" data-testid="integration-gsp">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-[14px] font-medium text-ink">GST provider (e-invoice and e-way bill)</h2>
        {c && <Badge tint={c.connected && !c.lastError ? "green" : undefined}>{!c.connected ? "Not set up" : c.lastError ? "Failing" : "Connected"}</Badge>}
      </div>
      {connection.isError && <Callout tone="critical">{problemMessage(connection.error, "Couldn’t load the connection.")}</Callout>}
      {c?.lastError && <p className="text-[12.5px] text-ink-2">Last error: {c.lastError}</p>}
      {c?.lastOkAt && <p className="text-[12.5px] text-ink-3">Last worked {formatDate(c.lastOkAt.slice(0, 10))}</p>}
      {c && <GspForm key={c.version ?? -1} c={c} />}
      <p className="text-[12.5px] text-ink-3">Use the account your GSP or the invoice portal gave you. Then choose it as the e-invoice provider in Settings.</p>
    </Card>
  );
}

function GspForm({ c }: { c: GspConnection }) {
  const qc = useQueryClient();
  const [v, setV] = useState({ einvoiceUrl: c.einvoiceUrl ?? "", ewayUrl: c.ewayUrl ?? "", authHeader: c.authHeader ?? "", key: "" });
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const save = useMutation({ mutationFn: () => api.put("/api/v1/gst-provider", { body: { ...v, ewayUrl: v.ewayUrl || undefined, key: v.key || undefined } }), onSuccess: (data) => qc.setQueryData(keys.gsp, data) });
  const test = useMutation({ mutationFn: () => api.post("/api/v1/gst-provider/test"), onSuccess: (data) => qc.setQueryData(keys.gsp, data) });
  const submit = () => {
    const found = formErrors(gspForm.safeParse(v));
    setErrors(found);
    setError(null);
    if (Object.keys(found).length > 0) return;
    save.mutate(undefined, { onSuccess: () => toast.success("Saved."), onError: (e) => setError(problemMessage(e, "Couldn’t save.")) });
  };
  const field = (key: keyof typeof v, label: string, secret = false) => (
    <Field label={label} error={errors[key]}><Input type={secret ? "password" : "text"} autoComplete="off" value={v[key]} onChange={(e) => setV({ ...v, [key]: e.target.value })} data-testid={`gsp-${key}`} /></Field>
  );
  return (
    <div className="grid gap-2 sm:grid-cols-2">
      {error && <div className="sm:col-span-2"><Callout tone="critical">{error}</Callout></div>}
      {field("einvoiceUrl", "E-invoice address")}
      {field("ewayUrl", "E-way bill address (optional)")}
      {field("authHeader", "Header the key goes in")}
      {field("key", c.connected ? "Key (leave empty to keep the saved one)" : "Key", true)}
      <div className="flex flex-wrap gap-2 sm:col-span-2">
        <Button size="sm" loading={save.isPending} onClick={submit} data-testid="gsp-save">Save</Button>
        <Button size="sm" variant="ghost" disabled={!c.connected} loading={test.isPending} onClick={() => test.mutate(undefined, { onError: (e) => setError(problemMessage(e, "Couldn’t test.")) })} data-testid="gsp-test">Test</Button>
      </div>
    </div>
  );
}
