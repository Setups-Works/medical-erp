"use client";

import { useState } from "react";
import type { Counter } from "@meno/api-client";
import { Button, Callout, Select, Skeleton } from "@meno/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { POS_LINE_COLUMNS } from "@meno/validation";
import { usePosCounters } from "../queries";
import { PosCustomerPicker } from "./PosCustomerPicker";
import { PosLineGrid } from "./PosLineGrid";

const INVOICE_VIEW = "sales.invoice.view";

export function PosBillingScreen() {
  const permissions = usePermissions();
  const canView = permissions.has(INVOICE_VIEW);
  const counters = usePosCounters(canView);
  const [pickedCounterId, setPickedCounterId] = useState("");

  if (permissions.isPending) return <main className="flex flex-col gap-3 p-4"><Skeleton className="h-10" /><Skeleton className="h-48" /></main>;
  if (permissions.isError || !canView) {
    return <main className="p-4" data-testid="pos-denied"><Callout tone="warning">You don&rsquo;t have permission to view POS billing. Ask the business owner if you need it.</Callout></main>;
  }
  if (counters.isPending) return <main className="flex flex-col gap-3 p-4"><Skeleton className="h-10" /><Skeleton className="h-48" /></main>;
  if (counters.isError) {
    return (
      <main className="p-4" data-testid="pos-error">
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void counters.refetch()}>Try again</Button>}>
          {problemMessage(counters.error, "Couldn't load the billing counters.")}
        </Callout>
      </main>
    );
  }

  const activeCounters = (counters.data?.items ?? []).filter((counter) => counter.active && counter.id);
  const selected = activeCounters.find((counter) => counter.id === pickedCounterId) ?? activeCounters[0];
  const columns = selected?.visibleLineColumns ?? [...POS_LINE_COLUMNS];

  return (
    <main className="flex min-h-full flex-col gap-3 p-3 sm:p-4" data-testid="pos-billing">
      <header className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <p className="text-[12px] text-ink-3">Sales / Counter</p>
          <h1 className="font-display text-[clamp(26px,3vw,32px)] font-semibold leading-tight tracking-[-0.022em] text-ink">POS billing</h1>
        </div>
        {selected && (
          <div className="w-full sm:w-64">
            <label htmlFor="pos-counter" className="mb-1 block text-[12px] font-medium text-ink-3">Counter</label>
            <Select
              value={selected.id ?? ""}
              onValueChange={setPickedCounterId}
              options={activeCounters.map((counter: Counter) => ({ value: counter.id ?? "", label: `${counter.name} · ${counter.branchName}` }))}
              aria-label="Billing counter"
              data-testid="pos-counter"
            />
          </div>
        )}
      </header>

      {permissions.has("party.customer.view") && <PosCustomerPicker />}

      {selected ? (
        <PosLineGrid lines={[]} visibleLineColumns={columns} />
      ) : (
        <Callout tone="warning" data-testid="pos-no-counter">
          No active counter is set up. Add one in <a className="font-medium underline underline-offset-2" href="/onboarding/devices/">Devices</a> before billing.
        </Callout>
      )}
      <Callout tone="info" data-testid="pos-lines-unavailable">
        Item search, batch selection, and invoice posting are separate POS features and are not available yet. No item or tax values are fabricated here.
      </Callout>
    </main>
  );
}
