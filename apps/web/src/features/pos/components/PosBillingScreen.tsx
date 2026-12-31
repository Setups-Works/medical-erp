"use client";

import { useEffect, useRef, useState } from "react";
import type { Counter, PosOptions } from "@marunthagam/api-client";
import { Button, Callout, Select, Skeleton } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { POS_LINE_COLUMNS } from "@marunthagam/validation";
import { usePosCounters, usePosOptions } from "../queries";
import { rememberCounter, rememberedCounter } from "../offline/counterChoice";
import { catalogueProblem } from "../offline/engine";
import type { OfflineCopy } from "@/features/offline/types";
import { useOfflineCounter } from "../offline/useOfflineCounter";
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
  const loaded = Boolean(counters.data && options.data);
  // Restarted without a connection: the copy the bill was started from. It stays until the server's own settings are here, so a
  // bill being typed is still on the screen when the connection returns.
  const [startedFrom, setStartedFrom] = useState<OfflineCopy | null>(null);
  if (offline && !loaded && startedFrom !== offline.catalogue) setStartedFrom(offline.catalogue);
  const startedAt = startedFrom ? rememberedCounter(startedFrom.branchId ?? "") : null;
  const selected = [pickedCounterId, startedAt?.id].flatMap((id) => activeCounters.find((counter) => counter.id === id) ?? [])[0] ?? activeCounters[0];
  const columns = selected?.visibleLineColumns ?? DEFAULT_COLUMNS;
  useEffect(() => {
    if (selected?.id && selected.branchId) rememberCounter({ id: selected.id, name: selected.name ?? "", branchId: selected.branchId, columns, hasCashDrawer: Boolean(selected.hasCashDrawer) });
  }, [selected, columns]);
  // What failed to load while cut off is asked for again as soon as the server answers.
  const wasCutOff = useRef(cutOff);
  const { isError: countersFailed, refetch: refetchCounters } = counters;
  const { isError: optionsFailed, refetch: refetchOptions } = options;
  useEffect(() => {
    if (wasCutOff.current && !cutOff) {
      if (countersFailed) void refetchCounters();
      if (optionsFailed) void refetchOptions();
    }
    wasCutOff.current = cutOff;
  }, [cutOff, countersFailed, optionsFailed, refetchCounters, refetchOptions]);

  if (permissions.isPending || (reading && !loaded)) return <div className="flex flex-col gap-3"><Skeleton className="h-10" /><Skeleton className="h-48" /></div>;
  // Cached permissions still count when a later look for them fails (a counter that lost its connection).
  if (!canBill) {
    return <div data-testid="pos-denied"><Callout tone="warning">You don&rsquo;t have permission to make counter bills. Ask the business owner if you need it.</Callout></div>;
  }
  if (offline) {
    const stale = catalogueProblem(offline.catalogue, new Date());
    if (stale) return <div data-testid="pos-offline-unavailable"><Callout tone="critical">{stale}</Callout></div>;
  }
  if (cutOff && !offline && !loaded) {
    return <div data-testid="pos-offline-unavailable"><Callout tone="critical">The server can&rsquo;t be reached and this computer has no offline copy for you. Billing resumes when the connection returns.</Callout></div>;
  }
  const failed = !cutOff && !loaded && (counters.isError || options.isError) && !counters.isFetching && !options.isFetching;
  const failure = failed && (
    <div data-testid="pos-error">
      <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => { void counters.refetch(); void options.refetch(); }}>Try again</Button>}>
        {problemMessage(counters.error ?? options.error, "Couldn't load the billing counter.")}
      </Callout>
    </div>
  );
  // Without the server's settings the screen is built from the copy, if there is one.
  const copy = loaded ? null : startedFrom;
  if (!loaded && !copy) return failure || <div className="flex flex-col gap-3"><Skeleton className="h-10" /><Skeleton className="h-48" /></div>;

  return (
    <>
      {failure}
      {/* A new counter is a new bill: its branch holds different stock. The same counter keeps its bill when the connection returns. */}
      <BillingCounter
        key={(copy ? startedAt?.id : selected?.id) ?? "none"}
        branchId={copy ? copy.branchId : (selected?.branchId ?? options.data?.branches?.[0]?.code)}
        options={copy ? copyOptions(copy) : options.data!}
        columns={copy ? (startedAt?.columns ?? DEFAULT_COLUMNS) : columns}
        offline={offline}
        hasCashDrawer={copy ? startedAt?.hasCashDrawer : selected?.hasCashDrawer}
        counter={copy ? (
          <span data-testid="pos-offline-counter">{startedAt ? `${startedAt.name} · ${copy.branchName}` : copy.branchName}</span>
        ) : selected ? (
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
    </>
  );
}

/** The counter's settings as the offline copy has them: its branch, its payment modes and nothing that needs the server. */
const copyOptions = (c: OfflineCopy): PosOptions => ({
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
});
