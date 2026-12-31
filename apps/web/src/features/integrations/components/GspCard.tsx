"use client";

import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import type { GspConnection } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, Field, Input, formatDate } from "@marunthagam/ui";
import { GSP_HEADERS_MAX, formErrors, gspForm } from "@marunthagam/validation";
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
  const [v, setV] = useState({ einvoiceUrl: c.einvoiceUrl ?? "", ewayUrl: c.ewayUrl ?? "", authHeader: c.authHeader ?? "", key: "", cancelUrl: c.cancelUrl ?? "" });
  const [headers, setHeaders] = useState((c.extraHeaders ?? []).map((name) => ({ name, value: "", saved: true })));
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const save = useMutation({ mutationFn: () => api.put("/api/v1/gst-provider", { body: { ...v, ewayUrl: v.ewayUrl || undefined, cancelUrl: v.cancelUrl || undefined, key: v.key || undefined, ...(headers.length > 0 || c.extraHeaders ? { extraHeaders: headers.map((h) => ({ name: h.name.trim(), value: h.value.trim() || undefined })) } : {}) } }), onSuccess: (data) => qc.setQueryData(keys.gsp, data) });
  const test = useMutation({ mutationFn: () => api.post("/api/v1/gst-provider/test"), onSuccess: (data) => qc.setQueryData(keys.gsp, data) });
  const submit = () => {
    const found = formErrors(gspForm.safeParse({ ...v, extraHeaders: headers }));
    setErrors(found);
    setError(null);
    if (Object.keys(found).length > 0) return;
    save.mutate(undefined, { onSuccess: () => toast.success("Saved."), onError: (e) => setError(problemMessage(e, "Couldn’t save.")) });
  };
  const setHeader = (i: number, patch: Partial<(typeof headers)[number]>) => setHeaders(headers.map((h, n) => (n === i ? { ...h, ...patch } : h)));
  const field = (key: keyof typeof v, label: string, secret = false) => (
    <Field label={label} error={errors[key]}><Input type={secret ? "password" : "text"} autoComplete="off" value={v[key]} onChange={(e) => setV({ ...v, [key]: e.target.value })} data-testid={`gsp-${key}`} /></Field>
  );
  return (
    <div className="grid gap-2 sm:grid-cols-2">
      {error && <div className="sm:col-span-2"><Callout tone="critical">{error}</Callout></div>}
      {field("einvoiceUrl", "E-invoice address")}
      {field("ewayUrl", "E-way bill address (optional)")}
      {field("cancelUrl", "Cancel e-invoice address (optional)")}
      {field("authHeader", "Header the key goes in")}
      {field("key", c.connected ? "Key (leave empty to keep the saved one)" : "Key", true)}
      <div className="flex flex-col gap-2 sm:col-span-2">
        <p className="text-[12.5px] text-ink-3">Some providers want more headers, such as your GSTIN or a product name. Their values are stored encrypted and not shown again.</p>
        {headers.map((h, i) => (
          <div key={i} className="grid grid-cols-[1fr_auto] gap-2 sm:grid-cols-[1fr_1fr_auto]" data-testid="gsp-header">
            <Field label="Header name" error={errors[`extraHeaders.${i}.name`]}><Input autoComplete="off" value={h.name} onChange={(e) => setHeader(i, { name: e.target.value, saved: false })} data-testid="gsp-header-name" /></Field>
            <Field className="order-last col-span-2 sm:order-none sm:col-span-1" label={h.saved ? "Value (leave empty to keep)" : "Value"} error={errors[`extraHeaders.${i}.value`]}><Input type="password" autoComplete="off" value={h.value} onChange={(e) => setHeader(i, { value: e.target.value })} data-testid="gsp-header-value" /></Field>
            <Button size="sm" variant="ghost" className="mt-6" onClick={() => setHeaders(headers.filter((_, n) => n !== i))} aria-label={`Remove header ${h.name || i + 1}`}>Remove</Button>
          </div>
        ))}
        {headers.length < GSP_HEADERS_MAX && <div><Button size="sm" variant="ghost" onClick={() => setHeaders([...headers, { name: "", value: "", saved: false }])} data-testid="gsp-header-add">Add a header</Button></div>}
      </div>
      <div className="flex flex-wrap gap-2 sm:col-span-2">
        <Button size="sm" loading={save.isPending} onClick={submit} data-testid="gsp-save">Save</Button>
        <Button size="sm" variant="ghost" disabled={!c.connected} loading={test.isPending} onClick={() => test.mutate(undefined, { onError: (e) => setError(problemMessage(e, "Couldn’t test.")) })} data-testid="gsp-test">Test</Button>
      </div>
    </div>
  );
}
