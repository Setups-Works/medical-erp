"use client";

import { useState } from "react";
import Link from "next/link";
import type { ReportCentre } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Field, Input, Select } from "@marunthagam/ui";
import { reportFilterForm } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import { useDeleteFilter, useSaveFilter } from "../queries";
import { filterHref, filterSummary } from "../utils";

/** Saved filters (RPT-13): a name, a report and what it filters by (date range and / or search, only where the report reads them). Opening one goes to the report with the filter applied. */
export function SavedFilters({ centre }: { centre: ReportCentre }) {
  const reports = (centre.reports ?? []).filter((r) => r.supportsDateRange || r.supportsSearch);
  const filters = centre.filters ?? [];
  const byCode = new Map((centre.reports ?? []).map((r) => [r.code ?? "", r]));
  const remove = useDeleteFilter();
  return (
    <section className="flex flex-col gap-3" aria-labelledby="saved-filters-title" data-testid="saved-filters">
      <div>
        <h2 id="saved-filters-title" className="text-[14px] font-medium text-ink">Saved filters</h2>
        <p className="text-[12.5px] text-ink-3">Only you can see these. Open one to jump to the report with the filter already set.</p>
      </div>
      {filters.length === 0 ? (
        <p className="text-[12.5px] text-ink-3" data-testid="saved-filters-empty">No saved filters yet.</p>
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="saved-filter-list">
          {filters.map((f) => {
            const report = byCode.get(f.reportCode ?? "");
            return (
              <li key={f.id} className="flex flex-wrap items-center justify-between gap-3 px-4 py-3" data-testid="saved-filter-row">
                <div className="flex min-w-0 flex-col">
                  <Link href={filterHref(report?.route ?? "/reports", f)} className="text-[13.5px] font-medium text-ink underline-offset-2 hover:underline">{f.name}</Link>
                  <span className="text-[12.5px] text-ink-3">{report?.label} · {filterSummary(f)}</span>
                </div>
                <Button variant="outline" size="sm" disabled={remove.isPending} onClick={() => remove.mutate(f.id ?? "")} aria-label={`Delete ${f.name}`} data-testid="saved-filter-delete">Delete</Button>
              </li>
            );
          })}
        </ul>
      )}
      {remove.isError && <Callout tone="critical">{problemMessage(remove.error, "Couldn't delete the filter.")}</Callout>}
      {reports.length > 0 && <NewFilter centre={centre} reports={reports.map((r) => ({ value: r.code ?? "", label: r.label ?? "" }))} />}
    </section>
  );
}

function NewFilter({ centre, reports }: { centre: ReportCentre; reports: { value: string; label: string }[] }) {
  const save = useSaveFilter();
  const [reportCode, setReportCode] = useState("");
  const [name, setName] = useState("");
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [search, setSearch] = useState("");
  const [errors, setErrors] = useState<Partial<Record<"reportCode" | "name" | "to" | "search", string>> & { form?: string }>({});
  const report = (centre.reports ?? []).find((r) => r.code === reportCode);
  const schema = reportFilterForm({ nameMax: centre.nameMax ?? 60, searchMax: centre.searchMax ?? 100 });

  function submit(e: React.FormEvent) {
    e.preventDefault();
    const parsed = schema.safeParse({ reportCode, name, from: report?.supportsDateRange ? from : "", to: report?.supportsDateRange ? to : "", search: report?.supportsSearch ? search : "" });
    if (!parsed.success) {
      const next: typeof errors = {};
      for (const issue of parsed.error.issues) {
        const key = issue.path[0] as "reportCode" | "name" | "to" | "search";
        next[key] ??= issue.message;
      }
      setErrors(next);
      return;
    }
    setErrors({});
    save.mutate(parsed.data, {
      onSuccess: () => {
        setName("");
        setFrom("");
        setTo("");
        setSearch("");
      },
      onError: (err) => setErrors({ form: problemMessage(err, "Couldn't save the filter.") }),
    });
  }

  return (
    <form onSubmit={submit} className="flex max-w-2xl flex-col gap-3" noValidate data-testid="saved-filter-form">
      <h3 className="text-[13.5px] font-medium text-ink">Save a new filter</h3>
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Report" error={errors.reportCode}>
          <Select value={reportCode} onValueChange={setReportCode} options={reports} placeholder="Choose a report" />
        </Field>
        <Field label="Name" error={errors.name}>
          <Input value={name} maxLength={centre.nameMax ?? 60} onChange={(e) => setName(e.target.value)} data-testid="saved-filter-name" />
        </Field>
        {report?.supportsDateRange && (
          <>
            <Field label="From">
              <DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Any date" />
            </Field>
            <Field label="To" error={errors.to}>
              <DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Any date" />
            </Field>
          </>
        )}
        {report?.supportsSearch && (
          <Field label="Search" error={errors.search}>
            <Input value={search} maxLength={centre.searchMax ?? 100} onChange={(e) => setSearch(e.target.value)} data-testid="saved-filter-search" />
          </Field>
        )}
      </div>
      {errors.form && <Callout tone="critical">{errors.form}</Callout>}
      <div>
        <Button type="submit" variant="outline" disabled={save.isPending} data-testid="saved-filter-save">{save.isPending ? "Saving…" : "Save filter"}</Button>
      </div>
    </form>
  );
}
