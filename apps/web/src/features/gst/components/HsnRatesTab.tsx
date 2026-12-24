"use client";

import { useMemo, useState } from "react";
import type { HsnRate } from "@marunthagam/api-client";
import { Button, Callout, DataList, Field, FilterBar, Pagination, SearchInput, Segmented, Select, type DataColumn } from "@marunthagam/ui";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { problemMessage } from "@/lib/problem";
import { HSN_PAGE_SIZE, useEndHsnRate, useHsnRates, useTaxRateChoices } from "../queries";
import { ANY, MIN_HSN_SEARCH, activeParam, hsnSearchTerm, percentText, periodText, rateLabel, todayIso, type StatusFilter } from "../utils";
import { EndDateButton } from "./EndDateButton";
import { EndDateForm } from "./EndDateForm";
import { HsnRateForm } from "./HsnRateForm";
import { RateStateBadge } from "./RateStateBadge";
import { FormSheet } from "@/components/FormSheet";

const STATUS_OPTIONS = [
  { value: "ALL", label: "All" },
  { value: "ACTIVE", label: "Active" },
  { value: "NOT_ACTIVE", label: "Not active" },
] as const;

/**
 * HSN rates: which tax rate each HSN code carries, and from when. Search by HSN (2+ digits, "/" focuses it, Esc clears),
 * filter by tax rate and status, add and end inline. With no tax rates yet the screen says so; Get GST
 * in the add form can create the first one. Needs taxation.settings.manage (the API checks every call).
 */
export function HsnRatesTab({ onOpenTaxRates }: { onOpenTaxRates: () => void }) {
  const [search, setSearch] = useState("");
  const q = hsnSearchTerm(useDebouncedValue(search));
  const [taxRateId, setTaxRateId] = useState(ANY);
  const [status, setStatus] = useState<StatusFilter>("ALL");
  const [page, setPage] = useState(0);
  const [adding, setAdding] = useState(false);
  const [ending, setEnding] = useState<HsnRate | null>(null);

  const choices = useTaxRateChoices();
  const rateItems = useMemo(() => choices.data?.items ?? [], [choices.data]);
  const filter = useMemo(() => ({ q, taxRateId: taxRateId === ANY ? undefined : taxRateId, active: activeParam(status) }), [q, taxRateId, status]);
  const rates = useHsnRates(filter, page);
  const end = useEndHsnRate();
  const today = todayIso();
  const list = rates.data?.items ?? [];
  const filtered = Boolean(q) || taxRateId !== ANY || status !== "ALL";
  const noRates = choices.isSuccess && rateItems.length === 0;
  const tooShort = search.trim().length > 0 && !hsnSearchTerm(search);

  const reset = () => setPage(0);
  const clearAll = () => {
    setSearch("");
    setTaxRateId(ANY);
    setStatus("ALL");
    reset();
  };
  const startEnding = (r: HsnRate) => {
    setAdding(false);
    setEnding(r);
  };

  const rateOptions = [{ value: ANY, label: "All" }, ...rateItems.map((r) => ({ value: r.id ?? "", label: rateLabel(r) }))];

  const columns: DataColumn<HsnRate>[] = [
    { id: "hsn", header: "HSN", track: "minmax(0,1fr)", cell: (r) => <span className="font-mono text-[13.5px] font-medium text-ink">{r.hsn}</span> },
    { id: "rate", header: "Rate", track: "minmax(0,1.4fr)", cell: (r) => <RateText row={r} /> },
    { id: "period", header: "Valid", track: "minmax(0,2fr)", cell: (r) => <span className="text-[13px] text-ink-2">{periodText(r)}</span> },
    { id: "state", header: "Status", track: "110px", cell: (r) => <RateStateBadge row={r} today={today} /> },
    { id: "act", header: "", track: "104px", className: "justify-self-end", cell: (r) => <EndDateButton validTo={r.validTo} label={`End date for HSN ${r.hsn}, from ${periodText(r)}`} onClick={() => startEnding(r)} /> },
  ];
  const stacked = (r: HsnRate) => (
    <>
      <span className="flex flex-wrap items-center gap-x-3 gap-y-1">
        <span className="font-mono text-[13.5px] font-medium text-ink">{r.hsn}</span>
        <RateText row={r} />
        <RateStateBadge row={r} today={today} />
        <span className="ml-auto">
          <EndDateButton validTo={r.validTo} label={`End date for HSN ${r.hsn}, from ${periodText(r)}`} onClick={() => startEnding(r)} />
        </span>
      </span>
      <span className="text-[12.5px] text-ink-3">{periodText(r)}</span>
    </>
  );

  return (
    <div className="flex flex-col gap-3">
      <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center">
        <SearchInput value={search} onChange={(v) => { setSearch(v); reset(); }} placeholder="Search by HSN code" label="Search HSN codes" data-testid="hsn-search" className="sm:w-[300px]" />
        <Segmented aria-label="HSN rate status" value={status} onValueChange={(v) => { setStatus(v as StatusFilter); reset(); }} options={STATUS_OPTIONS} />
        <Button className="sm:ml-auto" onClick={() => { setEnding(null); setAdding(true); }} disabled={!choices.isSuccess} data-testid="add-hsn-rate">
          Add HSN rate
        </Button>
      </div>
      {noRates ? (
        <div className="flex flex-wrap items-center gap-2 text-[12.5px] text-ink-3" data-testid="hsn-needs-rate">
          <span>No tax rates yet. Add one, or press Get GST while adding an HSN rate.</span>
          <Button variant="outline" size="sm" onClick={onOpenTaxRates} data-testid="open-tax-rates">
            Go to Tax rates
          </Button>
        </div>
      ) : tooShort ? (
        <p className="text-[12.5px] text-ink-3">Type at least {MIN_HSN_SEARCH} digits to search.</p>
      ) : null}

      <FilterBar onClear={clearAll} canClear={filtered} data-testid="hsn-filters">
        <Field label="Tax rate">
          <Select value={taxRateId} onValueChange={(v) => { setTaxRateId(v); reset(); }} options={rateOptions} />
        </Field>
      </FilterBar>

      <FormSheet open={adding} title="Add HSN rate" onClose={() => setAdding(false)}>
        <HsnRateForm rates={rateItems} onDone={() => setAdding(false)} />
      </FormSheet>
      {ending && (
        <EndDateForm
          testId="hsn-rate-end-form"
          summary={`HSN ${ending.hsn}, from ${periodText(ending)}`}
          validFrom={ending.validFrom}
          current={ending.validTo}
          save={(validTo) => end.mutateAsync({ id: ending.id ?? "", body: { validTo }, version: ending.version ?? 0 })}
          onDone={() => setEnding(null)}
        />
      )}

      {rates.isError || choices.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void Promise.all([rates.refetch(), choices.refetch()])}>
              Try again
            </Button>
          }
        >
          {problemMessage(rates.error ?? choices.error, "Couldn't load the HSN rates.")}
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
              "No HSN rate matches. Try another code or filter."
            ) : (
              <>
                <span className="font-medium text-ink">No HSN rates yet.</span>
                <span className="max-w-md px-4 text-[12.5px] text-ink-3">Your accountant confirms which rate each HSN code carries. Nothing is pre-loaded.</span>
              </>
            )
          }
          data-testid="hsn-rate-list"
        />
      )}
      {!rates.isError && <Pagination page={page} size={HSN_PAGE_SIZE} totalItems={rates.data?.totalItems ?? 0} totalPages={rates.data?.totalPages ?? 0} onPageChange={setPage} busy={rates.isFetching} noun="HSN rates" />}
    </div>
  );
}

/** The rate is shown from the row itself (the API sends rate and cess with each HSN rate). */
function RateText({ row }: { row: HsnRate }) {
  return (
    <span className="font-mono text-[13px] text-ink-2">
      {percentText(row.rate)} <span className="text-ink-3">+ {percentText(row.cess ?? "0.00")} cess</span>
    </span>
  );
}
