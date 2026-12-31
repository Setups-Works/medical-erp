"use client";

import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { ZohoStatus } from "@marunthagam/api-client";
import { Button, Callout, Card, Checkbox, DatePicker, Field, Input, PageHeader, formatDate } from "@marunthagam/ui";
import { zohoForm, type ZohoValues } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { indiaToday } from "@/features/platform/utils";
import { api } from "@/lib/api";
import { applyApiError, problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";

function save(blob: Blob, name: string) {
  const url = URL.createObjectURL(blob);
  const link = document.createElement("a");
  link.href = url;
  link.download = name;
  link.click();
  URL.revokeObjectURL(url);
}

const ACCEPT = "application/xml, application/problem+json;q=0.9";

/** /admin/integrations/accounting: Tally export (ACC-10, INT-03) and Zoho Books sync (INT-15). */
export function AccountingIntegrationsScreen() {
  const permissions = usePermissions();
  const canExport = permissions.has("accounting.integration.export");
  const manage = permissions.has("accounting.integration.manage");
  const [from, setFrom] = useState(() => `${indiaToday().slice(0, 8)}01`);
  const [to, setTo] = useState(() => indiaToday());
  const valid = Boolean(from && to && from <= to);
  const masters = useMutation({
    mutationFn: async () => save((await api.download("/api/v1/accounting/integrations/tally/masters", { accept: ACCEPT })).blob, "tally-ledgers.xml"),
  });
  const vouchers = useMutation({
    mutationFn: async () => save((await api.download("/api/v1/accounting/integrations/tally/vouchers", { query: { from, to }, accept: ACCEPT })).blob, `tally-vouchers-${from}-${to}.xml`),
  });
  if (!canExport) return <Callout tone="warning">You don&rsquo;t have permission to export the books.</Callout>;
  const error = masters.error ?? vouchers.error;
  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="Administration / Integrations" title="Accounting" description="Take your books to Tally, or send them to Zoho Books." />
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="From">
          <DatePicker value={from} onChange={setFrom} />
        </Field>
        <Field label="To" error={valid ? undefined : "Choose a date on or after the first one."}>
          <DatePicker value={to} onChange={setTo} />
        </Field>
      </div>
      {error && <Callout tone="critical">{problemMessage(error, "Couldn't make the file.")}</Callout>}
      <Card className="flex flex-col gap-3 p-4">
        <h2 className="text-[14px] font-medium text-ink">Tally</h2>
        <p className="text-[12.5px] text-ink-3">Import the ledgers first, then the vouchers.</p>
        <div className="flex flex-wrap gap-2">
          <Button size="sm" loading={masters.isPending} onClick={() => masters.mutate()}>
            Download ledgers
          </Button>
          <Button size="sm" loading={vouchers.isPending} disabled={!valid} onClick={() => vouchers.mutate()}>
            Download vouchers
          </Button>
        </div>
      </Card>
      {manage && <Zoho from={from} to={to} valid={valid} />}
    </div>
  );
}

function Zoho({ from, to, valid }: { from: string; to: string; valid: boolean }) {
  const qc = useQueryClient();
  const status = useQuery({ queryKey: keys.zoho, queryFn: () => api.get("/api/v1/accounting/integrations/zoho") });
  const sync = useMutation({
    mutationFn: () => api.post("/api/v1/accounting/integrations/zoho/sync", { body: { from, to } }),
    onSuccess: (data) => qc.setQueryData(keys.zoho, data),
  });
  return (
    <Card className="flex flex-col gap-3 p-4">
      <h2 className="text-[14px] font-medium text-ink">Zoho Books</h2>
      {status.isError && <Callout tone="critical">{problemMessage(status.error, "Couldn't load Zoho Books.")}</Callout>}
      {sync.isError && <Callout tone="critical">{problemMessage(sync.error, "Couldn't sync.")}</Callout>}
      {status.data?.lastError && <Callout tone="critical">{status.data.lastError}</Callout>}
      {status.data && (
        <>
          <p className="text-[12.5px] text-ink-3" data-testid="zoho-state">
            {status.data.connected ? (status.data.enabled ? "Connected and switched on." : "Connected, switched off.") : "Not connected."} {status.data.synced ?? 0} vouchers sent.
            {status.data.lastOkAt ? ` Last sync ${formatDate(status.data.lastOkAt)}.` : ""}
          </p>
          <ZohoForm status={status.data} />
          <div>
            <Button size="sm" loading={sync.isPending} disabled={!valid || !status.data.enabled} onClick={() => sync.mutate()}>
              Send vouchers to Zoho Books
            </Button>
          </div>
        </>
      )}
    </Card>
  );
}

function ZohoForm({ status }: { status: ZohoStatus }) {
  const qc = useQueryClient();
  const [error, setError] = useState<string | null>(null);
  const form = useForm<ZohoValues>({ resolver: zodResolver(zohoForm), values: { organisationId: status.organisationId ?? "", clientId: status.clientId ?? "", clientSecret: "", refreshToken: "", enabled: status.enabled ?? false } });
  const connect = useMutation({
    mutationFn: (v: ZohoValues) => api.put("/api/v1/accounting/integrations/zoho", { body: v }),
    onSuccess: (data) => qc.setQueryData(keys.zoho, data),
  });
  const errors = form.formState.errors;
  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      await connect.mutateAsync(v);
    } catch (e) {
      setError(applyApiError(e, form.setError));
    }
  });
  return (
    <form noValidate onSubmit={submit} className="grid gap-3 sm:grid-cols-2" data-testid="zoho-form">
      {error && <Callout tone="critical">{error}</Callout>}
      <Field label="Organisation ID" error={errors.organisationId?.message}>
        <Input inputMode="numeric" maxLength={40} {...form.register("organisationId")} />
      </Field>
      <Field label="Client ID" error={errors.clientId?.message}>
        <Input maxLength={120} autoComplete="off" {...form.register("clientId")} />
      </Field>
      <Field label="Client secret" error={errors.clientSecret?.message}>
        <Input type="password" maxLength={200} autoComplete="off" {...form.register("clientSecret")} />
      </Field>
      <Field label="Refresh token" error={errors.refreshToken?.message}>
        <Input type="password" maxLength={200} autoComplete="off" {...form.register("refreshToken")} />
      </Field>
      <label className="flex items-center gap-2 text-[13.5px] text-ink">
        <Checkbox {...form.register("enabled")} />
        Switch the sync on
      </label>
      <div>
        <Button type="submit" size="sm" loading={connect.isPending}>
          Save connection
        </Button>
      </div>
    </form>
  );
}
