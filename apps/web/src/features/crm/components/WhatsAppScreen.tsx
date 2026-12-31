"use client";

import Link from "next/link";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Button, Callout, Card, DataTable, Field, Input, PageHeader, Select, formatDate } from "@marunthagam/ui";
import { campaignForm, type CampaignValues } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { applyApiError, problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { BillTemplateCard } from "./BillTemplateCard";
import { TemplatePicker } from "./TemplatePicker";
import { WhatsAppProviderSection } from "./WhatsAppProviderSection";

const EVERYONE = "all";

/** /admin/integrations/whatsapp (ENG-01): connection state and broadcast campaigns. */
export function WhatsAppScreen() {
  const allowed = usePermissions().has("crm.campaign.manage");
  const book = useQuery({ queryKey: keys.campaigns, queryFn: () => api.get("/api/v1/crm/campaigns"), enabled: allowed });
  return (
    <div className="flex flex-col gap-4">
      <PageHeader
        eyebrow="Administration / Integrations"
        title="WhatsApp"
        description="Campaigns go only to customers who agreed to WhatsApp messages."
        actions={
          <Link href="/admin/integrations/whatsapp/usage/" className="text-[13px] font-medium text-ink underline">
            Templates, usage and cost
          </Link>
        }
      />
      {book.isError && <Callout tone="critical">{problemMessage(book.error, "Couldn't load WhatsApp.")}</Callout>}
      {book.data && !book.data.connected && (
        <Callout tone="warning">
          <span data-testid="whatsapp-state">WhatsApp is not connected. No message leaves Marunthagam until you set up one of the two ways below.</span>
        </Callout>
      )}
      {book.data?.connected && <Callout tone="info">WhatsApp is connected.</Callout>}
      <WhatsAppProviderSection />
      {allowed && <BillTemplateCard />}
      {allowed && book.data && <CampaignForm connected={Boolean(book.data.connected)} />}
      <DataTable
        label="Campaigns"
        rows={book.data?.items ?? []}
        getKey={(r) => r.id ?? ""}
        loading={book.isPending && allowed}
        emptyTitle="No campaigns yet."
        columns={[
          { key: "at", header: "Date", cell: (r) => (r.at ? formatDate(r.at) : "") },
          { key: "name", header: "Campaign", cell: (r) => r.name },
          { key: "sent", header: "Sent", numeric: true, cell: (r) => r.sent },
          { key: "failed", header: "Failed", numeric: true, cell: (r) => r.failed },
          { key: "skipped", header: "Not sent", numeric: true, cell: (r) => r.notSent },
        ]}
      />
    </div>
  );
}

function CampaignForm({ connected }: { connected: boolean }) {
  const qc = useQueryClient();
  const [error, setError] = useState<string | null>(null);
  const [campaignId, setCampaignId] = useState(() => crypto.randomUUID());
  const canPick = usePermissions().has("crm.segment.view");
  const segments = useQuery({ queryKey: keys.segments, queryFn: () => api.get("/api/v1/crm/segments"), enabled: canPick });
  const form = useForm<CampaignValues>({ resolver: zodResolver(campaignForm), defaultValues: { name: "", template: "shop_offer", segmentId: EVERYONE } });
  const send = useMutation({
    mutationFn: (v: CampaignValues) => api.post("/api/v1/crm/campaigns", { body: { id: campaignId, name: v.name, template: v.template, segmentId: v.segmentId === EVERYONE ? undefined : v.segmentId } }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.campaigns }),
  });
  const errors = form.formState.errors;
  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      await send.mutateAsync(v);
      setCampaignId(crypto.randomUUID());
      form.reset();
    } catch (e) {
      setError(applyApiError(e, form.setError));
    }
  });
  return (
    <Card className="p-4">
      <form noValidate onSubmit={submit} className="grid gap-3 sm:grid-cols-3" data-testid="campaign-form">
        <h2 className="text-[14px] font-medium text-ink sm:col-span-3">Send an offer</h2>
        {error && <Callout tone="critical">{error}</Callout>}
        <Field label="Campaign name" error={errors.name?.message}>
          <Input maxLength={100} {...form.register("name")} />
        </Field>
        <Controller control={form.control} name="template" render={({ field }) => <TemplatePicker label="Message" readyMade="shop_offer" value={field.value} onChange={field.onChange} error={errors.template?.message} />} />
        <Field label="Who gets it" error={errors.segmentId?.message}>
          <Controller control={form.control} name="segmentId" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={[{ value: EVERYONE, label: "Every customer who agreed" }, ...(segments.data?.items ?? []).map((s) => ({ value: s.id ?? "", label: s.name ?? "" }))]} />} />
        </Field>
        <div>
          <Button type="submit" size="sm" loading={send.isPending} disabled={!connected}>
            Send campaign
          </Button>
        </div>
      </form>
    </Card>
  );
}
