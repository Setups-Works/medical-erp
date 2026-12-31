"use client";

import { useState } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { Controller, useForm } from "react-hook-form";
import type { CustomerSalesSetup } from "@marunthagam/api-client";
import { Button, Callout, Card, Field, Input, Select, Skeleton } from "@marunthagam/ui";
import { salesSetupForm, type SalesSetupValues } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useSalesSetup, useSaveSalesSetup } from "../salesSetupQueries";

const NONE = "NONE";
const options = (items: readonly { id?: string; name?: string }[] | undefined) => [{ value: NONE, label: "Not set" }, ...(items ?? []).map((i) => ({ value: i.id ?? "", label: i.name ?? "" }))];
const picked = (v: string) => (v === NONE ? undefined : v);
const withPercent = (name: string | undefined, percent: string | undefined) => (name && percent ? `${name} (${Number(percent)}%)` : name);

function SalesSetupForm({ customerId, current, onDone }: { customerId: string; current: CustomerSalesSetup; onDone: () => void }) {
  const save = useSaveSalesSetup(customerId);
  const form = useForm<SalesSetupValues>({
    resolver: zodResolver(salesSetupForm),
    defaultValues: {
      rateLevel: current.rateLevel ?? NONE,
      routeId: current.routeId ?? NONE,
      salesmanId: current.salesmanId ?? NONE,
      salesmanCommissionPercent: current.salesmanCommissionPercent ?? "",
      agentId: current.agentId ?? NONE,
      agentCommissionPercent: current.agentCommissionPercent ?? "",
    },
  });
  const errors = form.formState.errors;
  const salesmanId = form.watch("salesmanId");
  const agentId = form.watch("agentId");
  const levels = [{ value: NONE, label: "Not set" }, ...(current.rateLevels ?? []).map((l) => ({ value: l.code ?? "", label: l.label ?? "" }))];
  const picker = (name: "rateLevel" | "routeId" | "salesmanId" | "agentId", list: { value: string; label: string }[]) => (
    <Controller control={form.control} name={name} render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={list} />} />
  );
  const percentOf = (person: string, value: string) => (person === NONE || value === "" ? undefined : Number(value));

  return (
    <form
      noValidate
      className="flex flex-col gap-3"
      onSubmit={form.handleSubmit((v) =>
        save.mutate(
          {
            body: { rateLevel: picked(v.rateLevel), routeId: picked(v.routeId), salesmanId: picked(v.salesmanId), agentId: picked(v.agentId), salesmanCommissionPercent: percentOf(v.salesmanId, v.salesmanCommissionPercent), agentCommissionPercent: percentOf(v.agentId, v.agentCommissionPercent) },
            version: current.version ?? undefined,
          },
          { onSuccess: onDone },
        ),
      )}
    >
      {save.isError && <Callout tone="critical">{problemMessage(save.error, "Couldn't save the route and salesman.")}</Callout>}
      <Field label="Price level" optional>
        {picker("rateLevel", levels)}
      </Field>
      <Field label="Route" hint="Routes are kept under Masters, Salesman management." optional>
        {picker("routeId", options(current.routes))}
      </Field>
      <Field label="Salesman" optional>
        {picker("salesmanId", options(current.salesmen))}
      </Field>
      {salesmanId !== NONE && (
        <Field label="Salesman commission %" hint="Leave empty to use the salesman's own percent." error={errors.salesmanCommissionPercent?.message} optional>
          <Input inputMode="decimal" data-testid="sales-setup-salesman-pct" {...form.register("salesmanCommissionPercent")} />
        </Field>
      )}
      <Field label="Agent" hint="Agents are kept under Masters, Agents." optional>
        {picker("agentId", options(current.agents))}
      </Field>
      {agentId !== NONE && (
        <Field label="Agent commission %" hint="Leave empty to use the agent's own percent." error={errors.agentCommissionPercent?.message} optional>
          <Input inputMode="decimal" data-testid="sales-setup-agent-pct" {...form.register("agentCommissionPercent")} />
        </Field>
      )}
      <div className="flex items-center justify-end gap-1">
        <Button variant="ghost" size="sm" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" size="sm" loading={save.isPending} data-testid="sales-setup-save">
          Save
        </Button>
      </div>
    </form>
  );
}

/** Price level, route and salesman of a wholesale customer. */
export function SalesSetupCard({ customerId }: { customerId: string }) {
  const permissions = usePermissions();
  const { data, isPending, error } = useSalesSetup(customerId);
  const [editing, setEditing] = useState(false);
  const rows: [string, string | undefined][] = [
    ["Price level", data?.rateLevels?.find((l) => l.code === data.rateLevel)?.label],
    ["Route", data?.routes?.find((r) => r.id === data.routeId)?.name],
    ["Salesman", withPercent(data?.salesmen?.find((s) => s.id === data.salesmanId)?.name, data?.salesmanCommissionPercent)],
    ["Agent", withPercent(data?.agents?.find((a) => a.id === data.agentId)?.name, data?.agentCommissionPercent)],
  ];

  return (
    <Card className="flex flex-col gap-3" data-testid="sales-setup">
      <h2 className="text-[13.5px] font-medium text-ink">Route and salesman</h2>
      {error ? (
        <Callout tone="critical">{problemMessage(error, "Couldn't load the route and salesman.")}</Callout>
      ) : isPending ? (
        <Skeleton className="h-10" />
      ) : (
        <>
          <dl className="grid gap-x-6 gap-y-3 sm:grid-cols-3">
            {rows.map(([label, value]) => (
              <div key={label}>
                <dt className="text-[12px] text-ink-3">{label}</dt>
                <dd className="text-[13.5px] text-ink">{value ?? "—"}</dd>
              </div>
            ))}
          </dl>
          {permissions.has("party.customer.create") && (
            <Button variant="outline" size="sm" className="self-start" onClick={() => setEditing(true)} data-testid="sales-setup-edit">
              Change
            </Button>
          )}
        </>
      )}
      <FormSheet open={editing} title="Route and salesman" onClose={() => setEditing(false)}>
        {data && <SalesSetupForm customerId={customerId} current={data} onDone={() => setEditing(false)} />}
      </FormSheet>
    </Card>
  );
}
