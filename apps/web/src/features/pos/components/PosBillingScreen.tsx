"use client";

import { useState } from "react";
import type { Counter } from "@meno/api-client";
import { Button, Callout, Select, Skeleton } from "@meno/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { POS_LINE_COLUMNS } from "@meno/validation";
import { usePosCounters, usePosOptions } from "../queries";
import { BillingCounter } from "./BillingCounter";

const CREATE_BILL = "sales.bill.create";

export function PosBillingScreen() {
  const permissions = usePermissions();
  const canBill = permissions.has(CREATE_BILL);
  const counters = usePosCounters(canBill);
  const options = usePosOptions(canBill);
  const [pickedCounterId, setPickedCounterId] = useState("");

  if (permissions.isPending) return <main className="flex flex-col gap-3 p-4"><Skeleton className="h-10" /><Skeleton className="h-48" /></main>;
  if (permissions.isError || !canBill) {
    return <main className="p-4" data-testid="pos-denied"><Callout tone="warning">You don&rsquo;t have permission to make counter bills. Ask the business owner if you need it.</Callout></main>;
  }
  if (counters.isPending || options.isPending) return <main className="flex flex-col gap-3 p-4"><Skeleton className="h-10" /><Skeleton className="h-48" /></main>;
  if (counters.isError || options.isError) {
    return (
      <main className="p-4" data-testid="pos-error">
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => { void counters.refetch(); void options.refetch(); }}>Try again</Button>}>
          {problemMessage(counters.error ?? options.error, "Couldn't load the billing counter.")}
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

      {!selected && (
        <Callout tone="info" data-testid="pos-no-counter">
          No counter is set up for this device. Bills are still saved; add one in <a className="font-medium underline underline-offset-2" href="/onboarding/devices/">Devices</a> to keep its columns.
        </Callout>
      )}
      {/* A new counter is a new bill: its branch holds different stock. */}
      <BillingCounter key={selected?.id ?? "none"} branchId={selected?.branchId ?? options.data?.branches?.[0]?.code} options={options.data!} columns={columns} />
    </main>
  );
}
