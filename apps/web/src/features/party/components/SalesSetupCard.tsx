"use client";

import { useState } from "react";
import type { CustomerSalesSetup } from "@meno/api-client";
import { Button, Callout, Card, Field, Select, Skeleton } from "@meno/ui";
import { FormSheet } from "@/components/FormSheet";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useSalesSetup, useSaveSalesSetup } from "../salesSetupQueries";

const NONE = "NONE";
const options = (items: readonly { id?: string; name?: string }[] | undefined) => [{ value: NONE, label: "Not set" }, ...(items ?? []).map((i) => ({ value: i.id ?? "", label: i.name ?? "" }))];
const picked = (v: string) => (v === NONE ? undefined : v);

function SalesSetupForm({ customerId, current, onDone }: { customerId: string; current: CustomerSalesSetup; onDone: () => void }) {
  const save = useSaveSalesSetup(customerId);
  const [rateLevel, setRateLevel] = useState(current.rateLevel ?? NONE);
  const [routeId, setRouteId] = useState(current.routeId ?? NONE);
  const [salesmanId, setSalesmanId] = useState(current.salesmanId ?? NONE);
  const levels = [{ value: NONE, label: "Not set" }, ...(current.rateLevels ?? []).map((l) => ({ value: l.code ?? "", label: l.label ?? "" }))];

  return (
    <form
      noValidate
      className="flex flex-col gap-3"
      onSubmit={(e) => {
        e.preventDefault();
        save.mutate({ body: { rateLevel: picked(rateLevel), routeId: picked(routeId), salesmanId: picked(salesmanId) }, version: current.version ?? undefined }, { onSuccess: onDone });
      }}
    >
      {save.isError && <Callout tone="critical">{problemMessage(save.error, "Couldn't save the route and salesman.")}</Callout>}
      <Field label="Price level" optional>
        <Select value={rateLevel} onValueChange={setRateLevel} options={levels} />
      </Field>
      <Field label="Route" hint="Routes are kept under Masters, Salesman management." optional>
        <Select value={routeId} onValueChange={setRouteId} options={options(current.routes)} />
      </Field>
      <Field label="Salesman" optional>
        <Select value={salesmanId} onValueChange={setSalesmanId} options={options(current.salesmen)} />
      </Field>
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
    ["Salesman", data?.salesmen?.find((s) => s.id === data.salesmanId)?.name],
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
