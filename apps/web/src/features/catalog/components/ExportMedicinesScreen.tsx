"use client";

import Link from "next/link";
import { useMemo, useState } from "react";
import { Button, Callout, Card, Field, Icon, PageHeader, SearchInput, Segmented, Select, Skeleton } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useExportItems, useItemOptions, type ItemFilter } from "../queries";
import { ANY, EXPORT_COLUMNS, MIN_SEARCH, exportMessage, fileNameFromDisposition, filterChoices, saveBlob, searchTerm } from "../utils";

type Status = "ACTIVE" | "INACTIVE" | "ALL";

const STATUS_OPTIONS = [
  { value: "ACTIVE", label: "Active" },
  { value: "INACTIVE", label: "Inactive" },
  { value: "ALL", label: "All" },
] as const;

/**
 * Medicine export (/masters/items/export, CAT-18): the Medicines list's filters, the columns the file will have, and a
 * choice of Excel or CSV. The file comes from GET /api/v1/items/export through the signed-in client and is saved under the
 * name the server chose. Needs catalog.item.export (the API checks it again). More than the API's limit of medicines is refused with a "narrow the filters" message.
 */
export function ExportMedicinesScreen() {
  const permissions = usePermissions();
  const options = useItemOptions();
  const download = useExportItems();
  const [search, setSearch] = useState("");
  const [manufacturerId, setManufacturerId] = useState(ANY);
  const [dosageForm, setDosageForm] = useState(ANY);
  const [schedule, setSchedule] = useState(ANY);
  const [status, setStatus] = useState<Status>("ACTIVE");
  const [format, setFormat] = useState<"XLSX" | "CSV">("XLSX");
  const [done, setDone] = useState<string | null>(null);

  const filter = useMemo<ItemFilter>(
    () => ({
      q: searchTerm(search),
      manufacturerId: manufacturerId === ANY ? undefined : manufacturerId,
      dosageForm: dosageForm === ANY ? undefined : dosageForm,
      schedule: schedule === ANY ? undefined : schedule,
      status,
    }),
    [search, manufacturerId, dosageForm, schedule, status],
  );
  const { manufacturers, forms, schedules } = filterChoices(options.data);
  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  const filtered = Boolean(filter.q) || manufacturerId !== ANY || dosageForm !== ANY || schedule !== ANY || status !== "ACTIVE";

  const header = <PageHeader eyebrow={<Link href="/masters/items/" className="hover:text-ink">Medicines</Link>} title="Export medicines" description="Download the medicine list as a file for a spreadsheet." className="mb-0" />;

  if (permissions.isPending) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Skeleton className="h-40" aria-busy="true" aria-label="Loading" />
      </div>
    );
  }
  if (permissions.isError || !permissions.has("catalog.item.export")) {
    return (
      <div className="flex flex-col gap-4" data-testid="export-denied">
        {header}
        <Callout tone="warning">You don’t have access to download the medicine list. Ask the business owner if you need it.</Callout>
      </div>
    );
  }

  const run = () => {
    setDone(null);
    download.mutate({ ...filter, format }, {
      onSuccess: ({ blob, contentDisposition }) => {
        const name = fileNameFromDisposition(contentDisposition);
        saveBlob(name, blob);
        setDone(name);
      },
    });
  };
  const clearAll = () => {
    setSearch("");
    setManufacturerId(ANY);
    setDosageForm(ANY);
    setSchedule(ANY);
    setStatus("ACTIVE");
  };

  return (
    <div className="flex flex-col gap-4">
      {header}
      {options.isError && (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void options.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(options.error, "Couldn’t load the filters.")}
        </Callout>
      )}
      <Card className="flex flex-col gap-4" data-testid="export-filters">
        <h2 className="text-[15px] font-medium text-ink">Which medicines</h2>
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
          <Field label="Search" hint={tooShort ? `Type at least ${MIN_SEARCH} letters.` : undefined}>
            <SearchInput value={search} onChange={setSearch} placeholder="Name, salt or code" label="Search medicines" data-testid="export-search" />
          </Field>
          <Field label="Manufacturer">
            <Select value={manufacturerId} onValueChange={setManufacturerId} options={manufacturers} />
          </Field>
          <Field label="Dosage form">
            <Select value={dosageForm} onValueChange={setDosageForm} options={forms} />
          </Field>
          <Field label="Schedule">
            <Select value={schedule} onValueChange={setSchedule} options={schedules} />
          </Field>
        </div>
        <div className="flex flex-wrap items-center gap-3">
          <Segmented aria-label="Status" value={status} onValueChange={(v) => setStatus(v as Status)} options={STATUS_OPTIONS} />
          {filtered && (
            <Button variant="ghost" size="sm" onClick={clearAll}>
              Clear filters
            </Button>
          )}
        </div>
      </Card>

      <Card className="flex flex-col gap-3" data-testid="export-columns">
        <h2 className="text-[15px] font-medium text-ink">What the file contains</h2>
        <p className="text-[13px] text-ink-3">One row per medicine, sorted by name, with these {EXPORT_COLUMNS.length} columns. They are the same as the medicine import, so the file can be imported again.</p>
        <ol className="flex flex-wrap gap-1.5">
          {EXPORT_COLUMNS.map((c) => (
            <li key={c} className="rounded-xs px-2 py-0.5 text-[12.5px] text-ink-2 shadow-[inset_0_0_0_1px_var(--line)]">
              {c}
            </li>
          ))}
        </ol>
      </Card>

      <Card className="flex flex-col gap-3">
        <p className="text-[13px] text-ink-3" data-testid="export-note">
          Excel keeps every code exactly as it is. CSV opens in Excel and in any spreadsheet app. Both can be imported again.
        </p>
        <div className="flex flex-wrap items-center gap-3">
          <Segmented aria-label="File type" value={format} onValueChange={(v) => setFormat(v as "XLSX" | "CSV")} options={[{ value: "XLSX", label: "Excel" }, { value: "CSV", label: "CSV" }]} />
          <Button loading={download.isPending} disabled={tooShort} onClick={run} data-testid="export-download" data-nav="export">
            <Icon name="download" />
            {format === "XLSX" ? "Download Excel" : "Download CSV"}
          </Button>
          <Link href="/masters/items/" className="inline-flex h-8 items-center rounded-ctl px-3 text-[13px] font-medium text-ink-2 hover:bg-hover pointer-coarse:h-10">
            Back to medicines
          </Link>
        </div>
        {download.isError && (
          <div data-testid="export-error">
            <Callout tone="critical">{exportMessage(download.error)}</Callout>
          </div>
        )}
        {done && !download.isError && (
          <p role="status" className="text-[13px] text-ink-2" data-testid="export-done">
            Downloaded {done}.
          </p>
        )}
      </Card>
    </div>
  );
}
