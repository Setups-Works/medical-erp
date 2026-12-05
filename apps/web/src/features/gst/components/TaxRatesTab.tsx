"use client";

import { useState } from "react";
import type { TaxRate } from "@meno/api-client";
import { Button, Callout, DataList, Pagination, Segmented, type DataColumn } from "@meno/ui";
import { problemMessage } from "@/lib/problem";
import { RATE_PAGE_SIZE, useEndTaxRate, useTaxRates } from "../queries";
import { SAVED_RATE_HINT, activeParam, inUseText, percentText, periodText, rateLabel, todayIso, type StatusFilter } from "../utils";
import { EndDateButton } from "./EndDateButton";
import { EndDateForm } from "./EndDateForm";
import { RateStateBadge } from "./RateStateBadge";
import { TaxRateForm } from "./TaxRateForm";
import { FormSheet } from "@/components/FormSheet";

const STATUS_OPTIONS = [
  { value: "ALL", label: "All" },
  { value: "ACTIVE", label: "Active" },
  { value: "NOT_ACTIVE", label: "Not active" },
] as const;

/**
 * Tax rates: the rates the pharmacy's accountant confirms (nothing is pre-loaded). Each shows its rate, cess, period, how
 * many HSN codes use it and whether it is in force; a saved rate is only ever given an end date. Add and end inline,
 * Esc closes the form. Needs taxation.settings.manage (the API checks every call).
 */
export function TaxRatesTab() {
  const [status, setStatus] = useState<StatusFilter>("ALL");
  const [page, setPage] = useState(0);
  const [adding, setAdding] = useState(false);
  const [ending, setEnding] = useState<TaxRate | null>(null);
  const rates = useTaxRates({ active: activeParam(status) }, page);
  const end = useEndTaxRate();
  const today = todayIso();
  const list = rates.data?.items ?? [];
  const filtered = status !== "ALL";

  const columns: DataColumn<TaxRate>[] = [
    { id: "rate", header: "Rate", track: "minmax(0,0.8fr)", cell: (r) => <span className="font-mono text-[13.5px] font-medium text-ink">{percentText(r.rate)}</span> },
    { id: "cess", header: "Cess", track: "minmax(0,0.8fr)", cell: (r) => <span className="font-mono text-[13px] text-ink-2">{percentText(r.cess)}</span> },
    { id: "period", header: "Valid", track: "minmax(0,2fr)", cell: (r) => <span className="text-[13px] text-ink-2">{periodText(r)}</span> },
    { id: "use", header: "Used by", track: "minmax(0,1.4fr)", cell: (r) => <span className="text-[13px] text-ink-2">{inUseText(r.inUse)}</span> },
    { id: "state", header: "Status", track: "110px", cell: (r) => <RateStateBadge row={r} today={today} /> },
    { id: "act", header: "", track: "104px", className: "justify-self-end", cell: (r) => <EndDateButton validTo={r.validTo} label={`End date for ${rateLabel(r)}`} onClick={() => { setAdding(false); setEnding(r); }} /> },
  ];

  const stacked = (r: TaxRate) => (
    <>
      <span className="flex flex-wrap items-center gap-x-3 gap-y-1">
        <span className="font-mono text-[13.5px] font-medium text-ink">{percentText(r.rate)}</span>
        <span className="font-mono text-[12.5px] text-ink-3">cess {percentText(r.cess)}</span>
        <RateStateBadge row={r} today={today} />
        <span className="ml-auto">
          <EndDateButton validTo={r.validTo} label={`End date for ${rateLabel(r)}`} onClick={() => { setAdding(false); setEnding(r); }} />
        </span>
      </span>
      <span className="text-[12.5px] text-ink-3">{periodText(r)}</span>
      <span className="text-[12.5px] text-ink-3">{inUseText(r.inUse)}</span>
    </>
  );

  return (
    <div className="flex flex-col gap-3">
      <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center">
        <Segmented
          aria-label="Tax rate status"
          value={status}
          onValueChange={(v) => {
            setStatus(v as StatusFilter);
            setPage(0);
          }}
          options={STATUS_OPTIONS}
        />
        <Button className="sm:ml-auto" onClick={() => { setEnding(null); setAdding(true); }} data-testid="add-tax-rate">
          Add rate
        </Button>
      </div>
      <p className="text-[12.5px] text-ink-3">{SAVED_RATE_HINT}</p>

      <FormSheet open={adding} title="Add tax rate" onClose={() => setAdding(false)}>
        <TaxRateForm onDone={() => setAdding(false)} />
      </FormSheet>
      {ending && (
        <EndDateForm
          testId="tax-rate-end-form"
          summary={rateLabel(ending)}
          validFrom={ending.validFrom}
          current={ending.validTo}
          save={(validTo) => end.mutateAsync({ id: ending.id ?? "", body: { validTo }, version: ending.version ?? 0 })}
          onDone={() => setEnding(null)}
        />
      )}

      {rates.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void rates.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(rates.error, "Couldn't load the tax rates.")}
        </Callout>
      ) : (
        <DataList
          items={list}
          getKey={(r) => r.id ?? ""}
          columns={columns}
          stacked={stacked}
          loading={rates.isPending}
          emptyTitle={
            filtered ? (
              "No tax rates match."
            ) : (
              <>
                <span className="font-medium text-ink">No tax rates yet.</span>
                <span className="max-w-md px-4 text-[12.5px] text-ink-3">Your accountant confirms which rates to record. Nothing is pre-loaded: add each rate yourself.</span>
              </>
            )
          }
          data-testid="tax-rate-list"
        />
      )}
      {!rates.isError && <Pagination page={page} size={RATE_PAGE_SIZE} totalItems={rates.data?.totalItems ?? 0} totalPages={rates.data?.totalPages ?? 0} onPageChange={setPage} busy={rates.isFetching} noun="tax rates" />}
    </div>
  );
}
