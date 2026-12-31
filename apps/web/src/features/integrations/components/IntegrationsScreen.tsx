"use client";

import Link from "next/link";
import { useQuery, useQueryClient, useMutation } from "@tanstack/react-query";
import { Badge, Button, Callout, Card, PageHeader, formatDate } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { GspCard } from "./GspCard";
import { PaymentLinksCard } from "./PaymentLinksCard";

type State = { label: string; on?: boolean; lastError?: string; lastOkAt?: string };

/** /admin/integrations (ADM-01): every connection with its status, last error, test and settings page. */
export function IntegrationsScreen() {
  const { has } = usePermissions();
  const qc = useQueryClient();
  const whatsapp = useQuery({ queryKey: keys.whatsappConnection, queryFn: () => api.get("/api/v1/whatsapp-connection"), enabled: has("notification.whatsapp.manage") });
  const sms = useQuery({ queryKey: ["integrations", "sms"], queryFn: () => api.get("/api/v1/sms"), enabled: has("notification.sms.view") });
  const email = useQuery({ queryKey: ["integrations", "email"], queryFn: () => api.get("/api/v1/email-settings"), enabled: has("notification.email.view") });
  const zoho = useQuery({ queryKey: keys.zoho, queryFn: () => api.get("/api/v1/accounting/integrations/zoho"), enabled: has("accounting.integration.manage") });
  const einvoice = useQuery({ queryKey: ["integrations", "einvoice"], queryFn: () => api.get("/api/v1/gst/e-invoices"), enabled: has("sales.einvoice.generate") });
  const provider = einvoice.data?.summary;
  const testWhatsApp = useMutation({ mutationFn: () => api.post("/api/v1/whatsapp-connection/test"), onSuccess: (data) => qc.setQueryData(keys.whatsappConnection, data) });
  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="Administration" title="Integrations" description="Outside services this business uses. Tests that send a message are on each settings page." />
      {testWhatsApp.isError && <Callout tone="critical">{problemMessage(testWhatsApp.error, "Couldn't test WhatsApp.")}</Callout>}
      <div className="grid gap-3 sm:grid-cols-2">
        {has("notification.whatsapp.manage") && (
          <Service
            name="WhatsApp Business"
            error={whatsapp.error}
            state={whatsapp.data && { label: !whatsapp.data.connected ? "Not set up" : whatsapp.data.enabled ? "On" : "Off", on: whatsapp.data.enabled, lastError: whatsapp.data.lastError, lastOkAt: whatsapp.data.lastOkAt }}
            href="/admin/integrations/whatsapp/"
            action={
              <Button size="sm" variant="ghost" loading={testWhatsApp.isPending} disabled={!whatsapp.data?.connected} onClick={() => testWhatsApp.mutate()}>
                Test
              </Button>
            }
          />
        )}
        {has("notification.sms.view") && <Service name="SMS" error={sms.error} state={sms.data && { label: sms.data.setting?.enabled ? "On" : "Off", on: Boolean(sms.data.setting?.enabled), lastError: sms.data.setting?.lastError, lastOkAt: sms.data.setting?.lastSentAt }} href="/admin/integrations/sms/" />}
        {has("notification.email.view") && <Service name="Email" error={email.error} state={email.data && { label: email.data.enabled ? "On" : "Off", on: email.data.enabled }} href="/admin/notifications/email/" />}
        {has("accounting.integration.export") && <Service name="Tally export" state={{ label: "Ready", on: true }} href="/admin/integrations/accounting/" />}
        {has("accounting.integration.manage") && <Service name="Zoho Books" error={zoho.error} state={zoho.data && { label: !zoho.data.connected ? "Not set up" : zoho.data.enabled ? "On" : "Off", on: zoho.data.enabled, lastError: zoho.data.lastError, lastOkAt: zoho.data.lastOkAt }} href="/admin/integrations/accounting/" />}
        <Service name="GST e-invoice provider" error={einvoice.error} state={{ label: !provider?.enabled ? "Not set up" : provider.provider === "TEST" ? "Test only" : (provider.provider ?? "Not set up"), on: false }} href="/gst/e-invoices/" />
        {has("payment.gateway.manage") && <PaymentLinksCard />}
        {has("hospital.ip.view") && <Service name="Hospital system (HMIS)" href="/admin/integrations/hospital/" note="Admissions, ward indents and IP bills. The hospital system connects with an API key." />}
        {has("hospital.rx.view") && <Service name="Clinic software and ABDM" href="/admin/integrations/prescriptions/" note="Prescriptions sent to you. Marunthagam is not an ABDM-certified system: an ABDM integrator sends them on with an API key." />}
        {has("sales.gsp.manage") && <GspCard />}
      </div>
    </div>
  );
}

function Service({ name, state, error, href, action, note }: { name: string; state?: State; error?: unknown; href?: string; action?: React.ReactNode; note?: string }) {
  return (
    <Card className="flex flex-col gap-2 p-4" data-testid={`integration-${name}`}>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-[14px] font-medium text-ink">{name}</h2>
        {state && <Badge tint={state.on ? "green" : undefined}>{state.on === undefined ? "Unavailable" : state.label}</Badge>}
      </div>
      {state && state.on === undefined && <p className="text-[12.5px] text-ink-3">{state.label}</p>}
      {note && <p className="text-[12.5px] text-ink-3">{note}</p>}
      {Boolean(error) && <Callout tone="critical">{problemMessage(error, "Couldn't load the status.")}</Callout>}
      {state?.lastError && <p className="text-[12.5px] text-ink-2">Last error: {state.lastError}</p>}
      {state?.lastOkAt && <p className="text-[12.5px] text-ink-3">Last worked {formatDate(state.lastOkAt)}</p>}
      <div className="flex flex-wrap items-center gap-3">
        {href && (
          <Link href={href} className="text-[13px] font-medium text-ink underline">
            {note ? "Open" : "Settings"}
          </Link>
        )}
        {action}
      </div>
    </Card>
  );
}
