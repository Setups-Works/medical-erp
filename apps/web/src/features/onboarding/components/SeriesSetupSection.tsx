"use client";

import Link from "next/link";
import { useMemo, useState } from "react";
import type { NumberSeries, NumberSeriesOptions } from "@marunthagam/api-client";
import { Button, Callout, Field, Input, Select, Skeleton, cn } from "@marunthagam/ui";
import { SERIES_MAX_LENGTH } from "@marunthagam/validation";
import { useCreateSeries, useNumberSeries, useSeriesOptions } from "@/features/admin/queries";
import { formToNewSeriesRequest, seriesPreview } from "@/features/admin/utils";
import { todayIso } from "@/features/gst/utils";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { suggestSeries, suggestedPadding, type SeriesSuggestion } from "../series";

/** Rows shown before "Show all": the first document types in the platform's order (bills, purchases, returns, notes). */
const FIRST_ROWS = 6;

/** Bill numbers for one branch in the current financial year: suggested prefixes, created in one press (PLT-05, AUT-02). */
export function SeriesSetupSection() {
  const permissions = usePermissions();
  if (!permissions.has("tenancy.numbering.manage")) return null;
  return <SeriesSetup />;
}

/** `branchId`: the branch a document was being made for. `onCreated`: every missing series was created. */
export function SeriesSetup({ branchId: wanted, onCreated }: { branchId?: string; onCreated?: () => void }) {
  const options = useSeriesOptions();
  const [picked, setPicked] = useState(wanted ?? "");
  const today = todayIso();
  const year = options.data?.financialYears?.find((f) => (f.startDate ?? "") <= today && today <= (f.endDate ?? ""));
  const branches = (options.data?.branches ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }));
  const branchId = branches.find((b) => b.value === picked)?.value ?? branches[0]?.value ?? "";

  return (
    <section className={cn("flex flex-col gap-3", !onCreated && "border-t border-line pt-6")} data-testid="onboarding-series">
      {onCreated ? (
        <p className="text-[13px] text-ink-2">These documents have no numbers yet in this branch. Change any prefix, then create them all.</p>
      ) : (
      <div>
        <h2 className="text-[14px] font-medium text-ink">Bill numbers</h2>
        <p className="text-[12.5px] text-ink-3">
          Every branch gets its bill numbers when you add it. To change a prefix, open{" "}
          <Link href="/admin/number-series/" className="underline underline-offset-2 hover:text-ink">Number series</Link>.
        </p>
      </div>
      )}
      {options.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void options.refetch()}>Try again</Button>}>
          {problemMessage(options.error, "Couldn't load the number series.")}
        </Callout>
      ) : options.isPending ? (
        <Skeleton className="h-32" />
      ) : !year || !branchId ? (
        <Callout tone="warning">Add a branch and a current financial year first, then come back to set bill numbers.</Callout>
      ) : (
        <>
          {branches.length > 1 && (
            <Field label="Branch">
              <Select value={branchId} onValueChange={setPicked} options={branches} className="sm:max-w-[280px]" />
            </Field>
          )}
          <BranchSeries key={branchId} options={options.data} branchId={branchId} fyId={year.id ?? ""} fyLabel={year.label ?? ""} onCreated={onCreated} />
        </>
      )}
    </section>
  );
}

type RowsProps = { options: NumberSeriesOptions; branchId: string; fyId: string; fyLabel: string; onCreated?: () => void };

function BranchSeries({ options, branchId, fyId, fyLabel, onCreated }: RowsProps) {
  const series = useNumberSeries({ branchId, fyId }, 0);
  const everywhere = useNumberSeries({ fyId }, 0);
  const usedPrefixes = useMemo(() => (everywhere.data?.items ?? []).map((x) => x.prefix ?? ""), [everywhere.data]);
  if (series.isError)
    return (
      <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void series.refetch()}>Try again</Button>}>
        {problemMessage(series.error, "Couldn't load the number series.")}
      </Callout>
    );
  if (series.isPending || everywhere.isPending) return <Skeleton className="h-32" />;
  return <SeriesRows options={options} existing={series.data.items ?? []} usedPrefixes={usedPrefixes} branchId={branchId} fyId={fyId} fyLabel={fyLabel} onCreated={onCreated} />;
}

function SeriesRows({ options, existing, usedPrefixes, branchId, fyId, fyLabel, onCreated }: RowsProps & { existing: NumberSeries[]; /** Prefixes of every branch: one can be used only once in a year. */ usedPrefixes: string[] }) {
  const create = useCreateSeries();
  const [prefixes, setPrefixes] = useState<Record<string, string>>({});
  const [all, setAll] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const missing = useMemo(() => suggestSeries(options.documentTypes ?? [], existing, usedPrefixes), [options.documentTypes, existing, usedPrefixes]);
  const max = options.maxLength ?? SERIES_MAX_LENGTH;
  const prefixOf = (s: SeriesSuggestion) => (prefixes[s.docType] ?? s.prefix).trim().toUpperCase();

  if (missing.length === 0) return <p className="text-[13px] text-ink-2" data-testid="series-ready">Every document type has a series for {fyLabel}.</p>;

  // One at a time; a refused series is reported and the rest are still created.
  const createAll = async () => {
    setBusy(true);
    setError(null);
    const failed: string[] = [];
    for (const s of missing) {
      const prefix = prefixOf(s);
      try {
        await create.mutateAsync(formToNewSeriesRequest({ branchId, docType: s.docType, fyId, prefix, padding: suggestedPadding(prefix, max), nextValue: 1 }));
      } catch (e) {
        failed.push(`${s.label}: ${problemMessage(e, "Couldn't create this series.")}`);
      }
    }
    setBusy(false);
    if (failed.length > 0) setError(failed.join(" "));
    else onCreated?.();
  };

  return (
    <div className="flex flex-col gap-3">
      {error && <Callout tone="critical">{error}</Callout>}
      <ul className="flex flex-col divide-y divide-line">
        {(all ? missing : missing.slice(0, FIRST_ROWS)).map((s) => (
          <li key={s.docType} className="flex flex-wrap items-center gap-3 py-2">
            <span className="min-w-0 flex-1 basis-32 text-[13.5px] text-ink">{s.label}</span>
            <Input
              aria-label={`Prefix for ${s.label}`}
              autoComplete="off"
              maxLength={10}
              className="w-24 font-mono uppercase"
              value={prefixes[s.docType] ?? s.prefix}
              onChange={(e) => setPrefixes((p) => ({ ...p, [s.docType]: e.target.value }))}
            />
            <span className="w-40 font-mono text-[13px] text-ink-2">{seriesPreview({ prefix: prefixOf(s), fyLabel, padding: suggestedPadding(prefixOf(s), max), nextValue: 1 }) ?? "—"}</span>
          </li>
        ))}
      </ul>
      <div className="flex flex-wrap items-center gap-2">
        <Button type="button" variant="outline" loading={busy} onClick={() => void createAll()} data-testid="create-series">
          Create {missing.length} series
        </Button>
        {missing.length > FIRST_ROWS && (
          <Button type="button" variant="ghost" size="sm" aria-expanded={all} onClick={() => setAll((v) => !v)}>
            {all ? "Show fewer" : `Show all ${missing.length}`}
          </Button>
        )}
      </div>
    </div>
  );
}
