"use client";

import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import type { PartyTransportDefaults } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, Field, Select, Skeleton } from "@marunthagam/ui";
import { partyTransportForm, type PartyTransportFormValues } from "@marunthagam/validation";
import { useDocumentMasters } from "@/features/sales/queries";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { usePartyTransport, useSetPartyTransport } from "../groupQueries";

const NONE = "none";

function TransportForm({ id, data }: { id: string; data: PartyTransportDefaults }) {
  const save = useSetPartyTransport(id);
  const [formError, setFormError] = useState<string | null>(null);
  // Only active transporters are offered; the one already saved stays in the list even if it was switched off since.
  const transporters = useDocumentMasters("transporters", { active: true }, 0);
  const options = [
    { value: NONE, label: "No default transporter" },
    ...(transporters.data?.items ?? []).map((t) => ({ value: t.id ?? "", label: t.name ?? "" })).filter((o) => o.value !== data.transporterId),
    ...(data.transporterId ? [{ value: data.transporterId, label: `${data.transporterName ?? "Transporter"}${data.transporterActive === false ? " (inactive)" : ""}` }] : []),
  ];
  const modes = [{ value: NONE, label: "No default mode" }, ...(data.transportModes ?? []).map((o) => ({ value: o.code ?? "", label: o.label ?? "" }))];
  const vehicles = [{ value: NONE, label: "No default vehicle type" }, ...(data.vehicleTypes ?? []).map((o) => ({ value: o.code ?? "", label: o.label ?? "" }))];
  const form = useForm<PartyTransportFormValues>({
    resolver: zodResolver(partyTransportForm),
    defaultValues: { transporterId: data.transporterId ?? NONE, transportMode: data.transportMode ?? NONE, vehicleType: data.vehicleType ?? NONE },
  });
  const { errors, isSubmitting, isDirty } = form.formState;
  const orNothing = (v: string) => (v === NONE ? undefined : v);
  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await save.mutateAsync({ body: { transporterId: orNothing(v.transporterId), transportMode: orNothing(v.transportMode), vehicleType: orNothing(v.vehicleType) }, version: data.version ?? 0 });
    } catch (e) {
      setFormError(problemMessage(e, "Couldn't save the default transport."));
    }
  });
  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3" data-testid="party-transport-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="grid gap-3 sm:grid-cols-3">
        <Field label="Transporter" error={errors.transporterId?.message}>
          <Controller control={form.control} name="transporterId" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={options} />} />
        </Field>
        <Field label="Transport mode" error={errors.transportMode?.message}>
          <Controller control={form.control} name="transportMode" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={modes} />} />
        </Field>
        <Field label="Vehicle type" error={errors.vehicleType?.message}>
          <Controller control={form.control} name="vehicleType" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={vehicles} />} />
        </Field>
      </div>
      <Button type="submit" size="sm" className="self-start" loading={isSubmitting} disabled={!isDirty} data-testid="transport-save">
        Save default transport
      </Button>
    </form>
  );
}

/**
 * A supplier's or customer's default transporter, transport mode and vehicle type (PTY-26), on its details page. GRN,
 * delivery and e-way bill documents will pre-fill from these later; none does yet. The tenant setting
 * party.transport_defaults switches the feature (off until the option values are signed off).
 */
export function PartyTransportCard({ id }: { id: string }) {
  const permissions = usePermissions();
  const transport = usePartyTransport(id);
  const canManage = permissions.has("party.transport.manage");
  const data = transport.data;
  const summary = data ? [data.transporterName ? `${data.transporterName}${data.transporterActive === false ? " (inactive)" : ""}` : null, data.transportModeLabel, data.vehicleTypeLabel].filter(Boolean).join(" · ") : "";

  return (
    <Card className="flex flex-col gap-4" data-testid="party-transport">
      <h2 className="text-[14px] font-medium text-ink">Transport defaults</h2>
      {transport.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void transport.refetch()}>Try again</Button>}>
          {problemMessage(transport.error, "Couldn't load the default transport.")}
        </Callout>
      ) : !data ? (
        <Skeleton className="h-24" />
      ) : (
        <>
          {!data.enabled && <Callout tone="info">Default transport is switched off for your business. An owner can turn it on in Settings.</Callout>}
          {data.transporterActive === false && (
            <p className="text-[13px] text-ink-3">
              <Badge tint="slate">Inactive</Badge> This transporter has been switched off. Pick another, or clear it.
            </p>
          )}
          {data.enabled && canManage ? <TransportForm key={data.version} id={id} data={data} /> : <p className="text-[13.5px] text-ink">Default transport: {summary || "none"}</p>}
          <p className="text-[12.5px] text-ink-3">New goods receipts, deliveries and e-way bills will start from these. Nothing uses them yet.</p>
        </>
      )}
    </Card>
  );
}
