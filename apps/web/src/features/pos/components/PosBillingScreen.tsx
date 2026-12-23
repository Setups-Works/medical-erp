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
/** Until a counter chooses its own columns, those that fit a 1280 px counter PC without scrolling sideways. */
const DEFAULT_COLUMNS = POS_LINE_COLUMNS.filter((c) => c !== "TAXABLE" && c !== "HSN");

/** Counter billing (/sales/pos): permission, the counter of this computer and its settings, then the bill. */
export function PosBillingScreen() {
  const permissions = usePermissions();
  const canBill = permissions.has(CREATE_BILL);
  const counters = usePosCounters(canBill);
  const options = usePosOptions(canBill);
  const [pickedCounterId, setPickedCounterId] = useState("");

  if (permissions.isPending) return <div className="flex flex-col gap-3"><Skeleton className="h-10" /><Skeleton className="h-48" /></div>;
  if (permissions.isError || !canBill) {
    return <div data-testid="pos-denied"><Callout tone="warning">You don&rsquo;t have permission to make counter bills. Ask the business owner if you need it.</Callout></div>;
  }
  if (counters.isPending || options.isPending) return <div className="flex flex-col gap-3"><Skeleton className="h-10" /><Skeleton className="h-48" /></div>;
  if (counters.isError || options.isError) {
    return (
      <div data-testid="pos-error">
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => { void counters.refetch(); void options.refetch(); }}>Try again</Button>}>
          {problemMessage(counters.error ?? options.error, "Couldn't load the billing counter.")}
        </Callout>
      </div>
    );
  }

  const activeCounters = (counters.data?.items ?? []).filter((counter) => counter.active && counter.id);
  const selected = activeCounters.find((counter) => counter.id === pickedCounterId) ?? activeCounters[0];
  const columns = selected?.visibleLineColumns ?? DEFAULT_COLUMNS;

  return (
    // A new counter is a new bill: its branch holds different stock.
    <BillingCounter
      key={selected?.id ?? "none"}
      branchId={selected?.branchId ?? options.data?.branches?.[0]?.code}
      options={options.data!}
      columns={columns}
      hasCashDrawer={selected?.hasCashDrawer}
      counter={selected ? (
        <div className="w-52 max-w-full">
          <Select
            className="h-8 px-2.5 text-[12.5px]"
            value={selected.id ?? ""}
            onValueChange={setPickedCounterId}
            options={activeCounters.map((counter: Counter) => ({ value: counter.id ?? "", label: `${counter.name} · ${counter.branchName}` }))}
            aria-label="Billing counter"
            data-testid="pos-counter"
          />
        </div>
      ) : (
        <span data-testid="pos-no-counter">No counter set up · <a className="underline underline-offset-2 hover:text-ink" href="/onboarding/devices/">Devices</a></span>
      )}
    />
  );
}
