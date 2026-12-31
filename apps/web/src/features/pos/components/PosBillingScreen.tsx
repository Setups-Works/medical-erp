"use client";

import { useEffect, useState } from "react";
import type { Counter, PosOptions } from "@marunthagam/api-client";
import { Button, Callout, Select, Skeleton } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { POS_LINE_COLUMNS } from "@marunthagam/validation";
import { usePosCounters, usePosOptions } from "../queries";
import { rememberCounter, rememberedCounter } from "../offline/counterChoice";
import { catalogueProblem } from "../offline/engine";
import { useOfflineCounter, type OfflineCounter } from "../offline/useOfflineCounter";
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
  const { cutOff, reading, offline } = useOfflineCounter();
  const activeCounters = (counters.data?.items ?? []).filter((counter) => counter.active && counter.id);
  const selected = activeCounters.find((counter) => counter.id === pickedCounterId) ?? activeCounters[0];
  const columns = selected?.visibleLineColumns ?? DEFAULT_COLUMNS;
  useEffect(() => {
    if (selected?.id && selected.branchId) rememberCounter({ id: selected.id, name: selected.name ?? "", branchId: selected.branchId, columns, hasCashDrawer: Boolean(selected.hasCashDrawer) });
  }, [selected, columns]);

  if (permissions.isPending || (reading && !(counters.data && options.data))) return <div className="flex flex-col gap-3"><Skeleton className="h-10" /><Skeleton className="h-48" /></div>;
  // Cached permissions still count when a later look for them fails (a counter that lost its connection).
  if (!canBill) {
    return <div data-testid="pos-denied"><Callout tone="warning">You don&rsquo;t have permission to make counter bills. Ask the business owner if you need it.</Callout></div>;
  }
  if (offline) {
    const stale = catalogueProblem(offline.catalogue, new Date());
    if (stale) return <div data-testid="pos-offline-unavailable"><Callout tone="critical">{stale}</Callout></div>;
  }
  // Restarted without a connection, the screen is built from the copy.
  if (offline && !(counters.data && options.data)) return <OfflineStart offline={offline} />;
  if (cutOff && !offline && !(counters.data && options.data)) {
    return <div data-testid="pos-offline-unavailable"><Callout tone="critical">The server can&rsquo;t be reached and this computer has no offline copy for you. Billing resumes when the connection returns.</Callout></div>;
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

  return (
    // A new counter is a new bill: its branch holds different stock.
    <BillingCounter
      key={selected?.id ?? "none"}
      branchId={selected?.branchId ?? options.data?.branches?.[0]?.code}
      options={options.data!}
      columns={columns}
      offline={offline}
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

/** The counter as the offline copy describes it: its branch, its payment modes and nothing that needs the server. */
function OfflineStart({ offline }: { offline: OfflineCounter }) {
  const c = offline.catalogue;
  const kept = rememberedCounter(c.branchId ?? "");
  const options: PosOptions = {
    branches: [{ code: c.branchId, label: c.branchName }],
    tenders: c.tenders,
    looseSale: c.looseSale,
    fefoOverride: c.fefoOverride,
    upiId: c.upiId,
    upiName: c.upiName,
    genders: c.genders,
    convert: false,
    manageServices: false,
    safetyMode: c.safetyMode,
    confirmSafety: c.confirmSafety,
  };
  return (
    <BillingCounter
      key={kept?.id ?? "none"}
      branchId={c.branchId}
      options={options}
      columns={kept?.columns ?? DEFAULT_COLUMNS}
      hasCashDrawer={kept?.hasCashDrawer}
      offline={offline}
      counter={<span data-testid="pos-offline-counter">{kept ? `${kept.name} · ${c.branchName}` : c.branchName}</span>}
    />
  );
}
