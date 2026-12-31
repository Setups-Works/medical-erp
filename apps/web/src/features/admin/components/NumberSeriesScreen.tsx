"use client";

import { useEffect, useState } from "react";
import type { NumberSeries } from "@marunthagam/api-client";
import { Badge, Button, Callout, EmptyState, Field, Icon, PageHeader, Pagination, Segmented, Select, Skeleton } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { SERIES_PAGE_SIZE, useNumberSeries, useSeriesOptions } from "../queries";
import { ANY, LOCKED_HINT } from "../utils";
import { NumberSeriesForm } from "./NumberSeriesForm";
import { FormSheet } from "@/components/FormSheet";

type Status = "ACTIVE" | "INACTIVE" | "ALL";
const STATUS_OPTIONS = [
  { value: "ACTIVE", label: "Active" },
  { value: "INACTIVE", label: "Inactive" },
  { value: "ALL", label: "All" },
] as const;

/**
 * Number series (/admin/number-series, PLT-05): how each document is numbered, one series per branch, document type and
 * financial year. Filter by branch, document type, year and status; server paging. Add and edit inline; a series is made
 * inactive, never deleted, and its prefix and digits lock once a number has been issued. Needs tenancy.numbering.manage
 * (the business owner); the API checks every call.
 */
export function NumberSeriesScreen() {
  const permissions = usePermissions();
  const [branch, setBranch] = useState(ANY);
  const [docType, setDocType] = useState(ANY);
  const [year, setYear] = useState(ANY);
  const [status, setStatus] = useState<Status>("ACTIVE");
  const [page, setPage] = useState(0);
  const [adding, setAdding] = useState(false);
  const [editingId, setEditingId] = useState<string | null>(null);
  const denied = !permissions.isPending && !permissions.isError && !permissions.has("tenancy.numbering.manage");
  const options = useSeriesOptions();
  const series = useNumberSeries(
    { branchId: branch === ANY ? undefined : branch, docType: docType === ANY ? undefined : docType, fyId: year === ANY ? undefined : year, active: status === "ALL" ? undefined : status === "ACTIVE" },
    page,
  );

  useEffect(() => setPage(0), [branch, docType, year, status]);

  const header = (
    <PageHeader
      eyebrow="Administration"
      title="Number series"
      description="How each document is numbered, per branch and financial year."
      className="mb-0"
      actions={!denied && <Button onClick={() => setAdding(true)} disabled={!options.data} data-testid="add-number-series">Add series</Button>}
    />
  );

  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to change number series. Ask the business owner if you need it.</Callout>
      </div>
    );
  }

  const choices = (all: { value: string; label: string }[]) => [{ value: ANY, label: "All" }, ...all];
  const branches = choices((options.data?.branches ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" })));
  const types = choices((options.data?.documentTypes ?? []).map((t) => ({ value: t.code ?? "", label: t.label ?? "" })));
  const years = choices((options.data?.financialYears ?? []).map((f) => ({ value: f.id ?? "", label: f.label ?? "" })));
  const list = series.data?.items ?? [];
  const filtered = branch !== ANY || docType !== ANY || year !== ANY || status !== "ACTIVE";

  return (
    <div className="flex flex-col gap-4">
      {header}
      <div className="flex flex-col gap-3">
        <div className="grid gap-3 sm:grid-cols-3 lg:max-w-[780px]">
          <Field label="Branch">
            <Select value={branch} onValueChange={setBranch} options={branches} />
          </Field>
          <Field label="Document type">
            <Select value={docType} onValueChange={setDocType} options={types} />
          </Field>
          <Field label="Financial year">
            <Select value={year} onValueChange={setYear} options={years} />
          </Field>
        </div>
        <div>
          <Segmented aria-label="Status" value={status} onValueChange={(v) => setStatus(v as Status)} options={STATUS_OPTIONS} />
        </div>
      </div>

      <FormSheet open={adding && !!options.data} title="Add number series" onClose={() => setAdding(false)}>
        {options.data && <NumberSeriesForm options={options.data} onDone={() => setAdding(false)} />}
      </FormSheet>
      <FormSheet open={editingId !== null && !!options.data} title="Edit number series" onClose={() => setEditingId(null)}>
        {options.data && list.find((s) => s.id === editingId) && <NumberSeriesForm series={list.find((s) => s.id === editingId)} options={options.data} onDone={() => setEditingId(null)} />}
      </FormSheet>

      {series.isError || options.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void Promise.all([series.refetch(), options.refetch()])}>
              Try again
            </Button>
          }
        >
          {problemMessage(series.error ?? options.error, "Couldn't load the number series.")}
        </Callout>
      ) : series.isPending || options.isPending ? (
        <Skeleton className="h-48" />
      ) : list.length === 0 ? (
        <EmptyState
          title={filtered ? "No number series match." : "No number series yet."}
          action={!filtered && <p className="max-w-sm text-[12.5px] text-ink-3">Each branch needs a series for every document type and financial year before it can post documents.</p>}
        />
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="number-series-list">
          {list.map((s) => (
            <li key={s.id} className="px-4 py-3">
              <SeriesRow series={s} onEdit={() => setEditingId(s.id ?? null)} />
            </li>
          ))}
        </ul>
      )}
      <Pagination page={page} size={SERIES_PAGE_SIZE} totalItems={series.data?.totalItems ?? 0} totalPages={series.data?.totalPages ?? 0} onPageChange={setPage} busy={series.isFetching} noun="series" />
    </div>
  );
}

function SeriesRow({ series, onEdit }: { series: NumberSeries; onEdit: () => void }) {
  const dim = series.active ? "text-ink" : "text-ink-3";
  return (
    <div className="flex min-h-9 flex-wrap items-center gap-x-4 gap-y-1">
      <span className="flex min-w-0 flex-1 basis-56 flex-col">
        <span className={`text-[13.5px] font-medium ${dim}`}>
          {series.docTypeLabel} <span className="font-mono text-[12px] font-normal text-ink-3">{series.docType}</span>
        </span>
        <span className="text-[12.5px] text-ink-3">
          {series.branchName} · {series.fyLabel}
        </span>
      </span>
      <span className={`font-mono text-[15px] font-medium ${dim}`} data-testid="series-next">
        {series.preview}
      </span>
      <span className="ml-auto flex items-center gap-2">
        {series.locked && (
          <Badge tint="blue">
            <span title={LOCKED_HINT} className="inline-flex items-center gap-1">
              <Icon name="lock" />
              Locked
            </span>
          </Badge>
        )}
        {!series.active && <Badge tint="slate">Inactive</Badge>}
        <Button variant="ghost" size="sm" onClick={onEdit} aria-label={`Edit ${series.docTypeLabel}, ${series.branchName}, ${series.fyLabel}`}>
          Edit
        </Button>
      </span>
    </div>
  );
}
