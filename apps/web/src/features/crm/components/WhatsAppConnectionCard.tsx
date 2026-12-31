"use client";

import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { WhatsAppConnection } from "@marunthagam/api-client";
import { Button, Callout, Card, Checkbox, Field, Input, formatDate } from "@marunthagam/ui";
import { whatsappConnectionForm, type WhatsAppConnectionValues } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { applyApiError, problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";

/** Connect, test, status and last error (ADM-01 for WhatsApp), with delivery counts (ENG-01). */
export function WhatsAppConnectionCard() {
  const allowed = usePermissions().has("notification.whatsapp.manage");
  const qc = useQueryClient();
  const status = useQuery({ queryKey: keys.whatsappConnection, queryFn: () => api.get("/api/v1/whatsapp-connection"), enabled: allowed });
  const test = useMutation({ mutationFn: () => api.post("/api/v1/whatsapp-connection/test"), onSuccess: (data) => qc.setQueryData(keys.whatsappConnection, data) });
  if (!allowed) return null;
  const s = status.data;
  return (
    <Card className="flex flex-col gap-3 p-4">
      <h2 className="text-[14px] font-medium text-ink">WhatsApp Business connection</h2>
      {status.isError && <Callout tone="critical">{problemMessage(status.error, "Couldn't load the connection.")}</Callout>}
      {test.isError && <Callout tone="critical">{problemMessage(test.error, "Couldn't test the connection.")}</Callout>}
      {s?.lastError && <Callout tone="critical">{s.lastError}</Callout>}
      {s && (
        <>
          <p className="text-[12.5px] text-ink-3" data-testid="connection-state">
            {s.connected ? (s.enabled ? "Connected and switched on." : "Saved, switched off.") : "Not set up."} Sent {s.accepted ?? 0} · delivered {s.delivered ?? 0} · read {s.read ?? 0} · failed {s.failed ?? 0}.
            {s.lastOkAt ? ` Last checked ${formatDate(s.lastOkAt)}.` : ""}
          </p>
          {s.webhookPath && <p className="break-all text-[12.5px] text-ink-3">Webhook address for delivery reports: this server&rsquo;s address followed by {s.webhookPath}</p>}
          <ConnectionForm status={s} />
          <div>
            <Button size="sm" variant="ghost" loading={test.isPending} disabled={!s.connected} onClick={() => test.mutate()}>
              Test connection
            </Button>
          </div>
        </>
      )}
    </Card>
  );
}

function ConnectionForm({ status }: { status: WhatsAppConnection }) {
  const qc = useQueryClient();
  const [error, setError] = useState<string | null>(null);
  const form = useForm<WhatsAppConnectionValues>({ resolver: zodResolver(whatsappConnectionForm), values: { phoneNumberId: status.phoneNumberId ?? "", language: status.language ?? "en", accessToken: "", appSecret: "", verifyToken: "", enabled: status.enabled ?? false } });
  const save = useMutation({
    mutationFn: (v: WhatsAppConnectionValues) => api.put("/api/v1/whatsapp-connection", { body: v }),
    onSuccess: (data) => qc.setQueryData(keys.whatsappConnection, data),
  });
  const errors = form.formState.errors;
  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      await save.mutateAsync(v);
    } catch (e) {
      setError(applyApiError(e, form.setError));
    }
  });
  return (
    <form noValidate onSubmit={submit} className="grid gap-3 sm:grid-cols-2" data-testid="connection-form">
      {error && <Callout tone="critical">{error}</Callout>}
      <Field label="Phone number ID" error={errors.phoneNumberId?.message}>
        <Input inputMode="numeric" maxLength={40} {...form.register("phoneNumberId")} />
      </Field>
      <Field label="Template language" error={errors.language?.message}>
        <Input maxLength={5} {...form.register("language")} />
      </Field>
      <Field label="Access token" error={errors.accessToken?.message}>
        <Input type="password" maxLength={600} autoComplete="off" {...form.register("accessToken")} />
      </Field>
      <Field label="App secret" error={errors.appSecret?.message}>
        <Input type="password" maxLength={200} autoComplete="off" {...form.register("appSecret")} />
      </Field>
      <Field label="Webhook verify token" error={errors.verifyToken?.message}>
        <Input type="password" maxLength={100} autoComplete="off" {...form.register("verifyToken")} />
      </Field>
      <label className="flex items-center gap-2 text-[13.5px] text-ink">
        <Checkbox {...form.register("enabled")} />
        Send messages through this connection
      </label>
      <div>
        <Button type="submit" size="sm" loading={save.isPending}>
          Save connection
        </Button>
      </div>
    </form>
  );
}
