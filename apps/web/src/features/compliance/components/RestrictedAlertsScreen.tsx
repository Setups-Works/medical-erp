"use client";

import Link from "next/link";
import { useState } from "react";
import type { RestrictedAlertRow } from "@marunthagam/api-client";
import { Badge, Button, Callout, Checkbox, DataList, Field, Pagination, ReportPage, SearchInput, Select, formatCount, formatDate, formatMoney, type DataColumn } from "@marunthagam/ui";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useRestrictedAlertOptions, useRestrictedAlerts } from "../queries";
import { ALERT_PAGE_SIZE, ALL_SCHEDULES, alertChips, bannedLabel, filterToQuery, medicineDetail } from "../restrictedAlerts";

const VIEW = "compliance.alerts.view";

/**
 * Restricted medicine alerts (/compliance/alerts, CMP-09): for every restricted medicine, the warning and the steps counter
 * billing will show, taken only from what the pharmacy recorded in Drug classification, plus whether the medicine is on the
 * banned / recalled list. Read only. Counter billing does not exist yet, so nothing is shown or blocked at the sale: the page
 * says so. Marunthagam supplies no rule: a choice nobody recorded reads "Not confirmed yet". Needs compliance.alerts.view.
 * Keyboard: "/" focuses search.
 */
export function RestrictedAlertsScreen() {
  const permissions = usePermissions();
  const allowed = permissions.has(VIEW);
  const denied = !permissions.isPending && !permissions.isError && !allowed;
  const [search, setSearch] = useState("");
  const [schedule, setSchedule] = useState(ALL_SCHEDULES);
  const [onlyBanned, setOnlyBanned] = useState(false);
  const [page, setPage] = useState(0);
  const debounced = useDebouncedValue(search);
  const { query } = filterToQuery({ q: debounced, schedule, onlyBanned });
  const typing = filterToQuery({ q: search, schedule, onlyBanned }).searchMessage;
  const options = useRestrictedAlertOptions(allowed);
  const alerts = useRestrictedAlerts(query, page, allowed);
  const summary = alerts.data?.summary;

  const header = {
    eyebrow: "Compliance",
    title: "Restricted medicine alerts",
    description: "The warnings and steps the counter will show for restricted medicines.",
  };

  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see the restricted medicine alerts. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  const scheduleOptions = [
    { value: ALL_SCHEDULES, label: "All schedules" },
    ...(options.data?.schedules ?? []).map((s) => ({ value: s.code ?? "", label: s.status === "NOT_CONFIRMED" ? `${s.label} (not confirmed yet)` : (s.label ?? "") })),
  ];
  const reset = <T,>(set: (v: T) => void) => (v: T) => {
    set(v);
    setPage(0);
  };
  const filtered = Boolean(query.q) || Boolean(query.schedule) || Boolean(query.onlyBanned);
  const figures = summary
    ? [
        { label: "Restricted medicines", value: formatCount(summary.restrictedMedicines ?? 0), hint: "Active medicines with a schedule or a prescription flag" },
        { label: "With a banned or recalled match", value: formatCount(summary.withBannedMatch ?? 0), hint: "On your banned and recalled list" },
        { label: "With rules not confirmed yet", value: formatCount(summary.withUnconfirmedRules ?? 0), hint: "A step is missing in Drug classification" },
      ]
    : undefined;

  const filters = (
    <div className="flex flex-col gap-3" data-testid="alert-filters">
      <div className="flex flex-col gap-2 lg:flex-row lg:items-center">
        <SearchInput value={search} onChange={reset(setSearch)} placeholder="Medicine name, generic name or code" label="Search restricted medicines" data-testid="alert-search" />
        <label className="flex items-center gap-2 text-[13.5px] text-ink-2">
          <Checkbox checked={onlyBanned} onChange={(e) => reset(setOnlyBanned)(e.target.checked)} data-testid="alert-only-banned" />
          Only banned or recalled
        </label>
      </div>
      {typing && search.trim() !== "" && <p className="text-[12.5px] text-ink-3">{typing}</p>}
      <div className="sm:max-w-[270px]" data-testid="alert-schedule">
        <Field label="Schedule">
          <Select value={schedule} onValueChange={reset(setSchedule)} options={scheduleOptions} disabled={options.isPending || options.isError} />
        </Field>
      </div>
    </div>
  );

  return (
    <ReportPage
      {...header}
      filters={filters}
      figures={figures}
      footer={<Pagination page={page} size={ALERT_PAGE_SIZE} totalItems={alerts.data?.totalItems ?? 0} totalPages={alerts.data?.totalPages ?? 0} onPageChange={setPage} busy={alerts.isFetching} noun="medicines" />}
    >
      <div className="flex flex-col gap-2" data-testid="alert-notices">
        <Callout tone="warning">
          Counter billing stops a sale without a prescription only for schedules where your pharmacy recorded that one is needed.
        </Callout>
        <Callout tone="info">
          Marunthagam does not come with the legal rules. Every step here is what your pharmacy recorded in{" "}
          <Link href="/masters/schedules/" className="underline underline-offset-2 hover:text-ink" data-testid="alert-classification-link">
            Drug classification
          </Link>
          . &ldquo;Not confirmed yet&rdquo; means nobody has recorded that choice. The NPPA ceiling price is the one your pharmacy recorded under Ceiling prices. Not built: blocking a sale, rules per customer, and acknowledging an alert.
        </Callout>
      </div>
      {options.isError && <Callout tone="critical">{problemMessage(options.error, "Couldn't load the schedules for the filter.")}</Callout>}
      {alerts.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void alerts.refetch()} data-testid="alert-retry">
              Try again
            </Button>
          }
        >
          {problemMessage(alerts.error, "Couldn't load the restricted medicine alerts.")}
        </Callout>
      ) : (
        <DataList
          items={alerts.data?.items ?? []}
          getKey={(r) => r.itemId ?? ""}
          columns={COLUMNS}
          stacked={stacked}
          loading={alerts.isPending}
          emptyTitle={filtered ? "No restricted medicines match." : "No restricted medicines yet. A medicine appears here once it has a schedule other than OTC, or needs a prescription."}
          data-testid="alert-list"
        />
      )}
    </ReportPage>
  );
}

const scheduleText = (r: RestrictedAlertRow) => (r.scheduleCode ? (r.scheduleLabel ?? r.scheduleCode) : "No schedule set");

function Chips({ row }: { row: RestrictedAlertRow }) {
  return (
    <span className="flex min-w-0 flex-wrap items-center gap-1.5" data-testid="alert-chips">
      {alertChips(row).map((c) => (
        <span key={c.key} title={c.title} className="max-w-full">
          <Badge tint={c.tint} className="max-w-full whitespace-normal">
            {c.label}
          </Badge>
        </span>
      ))}
    </span>
  );
}

function BannedFlag({ row }: { row: RestrictedAlertRow }) {
  if (!row.banned) return <span className="text-ink-3">No match</span>;
  return (
    <span className="flex min-w-0 flex-col gap-1" data-testid="alert-banned">
      <span>
        <Badge tint={row.banned.kind === "RECALLED" ? "amber" : "red"}>{bannedLabel(row.banned.kind)}</Badge>
      </span>
      <span className="text-[12.5px] break-words text-ink-2">
        {row.banned.title}
        {row.banned.batchNo ? ` · Batch ${row.banned.batchNo}` : ""}
      </span>
    </span>
  );
}

function CeilingCell({ row }: { row: RestrictedAlertRow }) {
  if (!row.ceiling) return <span className="text-ink-3">None recorded</span>;
  return (
    <span className="flex min-w-0 flex-col" data-testid="alert-ceiling">
      <span className="font-medium text-ink tabular-nums">{formatMoney(row.ceiling.ceilingPrice)}</span>
      <span className="text-[12.5px] break-words text-ink-3">
        {row.ceiling.notificationNo}
        {row.ceiling.validFrom ? ` · from ${formatDate(row.ceiling.validFrom)}` : ""}
      </span>
    </span>
  );
}

const COLUMNS: DataColumn<RestrictedAlertRow>[] = [
  {
    id: "medicine",
    header: "Medicine",
    track: "minmax(0,2fr)",
    cell: (r) => (
      <span className="flex min-w-0 flex-col">
        <span className="truncate font-medium text-ink">{r.name}</span>
        <span className="truncate text-[12.5px] text-ink-3">{medicineDetail(r) || "No other details"}</span>
      </span>
    ),
  },
  { id: "schedule", header: "Schedule", track: "minmax(0,1fr)", cell: (r) => <Badge tint="slate">{scheduleText(r)}</Badge> },
  { id: "steps", header: "At billing", track: "minmax(0,2.4fr)", cell: (r) => <Chips row={r} /> },
  { id: "ceiling", header: "NPPA ceiling price", track: "minmax(0,1.3fr)", cell: (r) => <CeilingCell row={r} /> },
  { id: "banned", header: "Banned or recalled", track: "minmax(0,1.6fr)", cell: (r) => <BannedFlag row={r} /> },
];

const stacked = (r: RestrictedAlertRow) => (
  <span className="flex min-w-0 flex-col gap-2">
    <span className="flex min-w-0 flex-wrap items-center gap-2">
      <span className="font-medium break-words text-ink">{r.name}</span>
      <Badge tint="slate">{scheduleText(r)}</Badge>
    </span>
    {medicineDetail(r) && <span className="text-[12.5px] break-words text-ink-3">{medicineDetail(r)}</span>}
    <Chips row={r} />
    {r.ceiling && (
      <span className="text-[12.5px] text-ink-2">
        NPPA ceiling price <CeilingCell row={r} />
      </span>
    )}
    {r.banned && <BannedFlag row={r} />}
  </span>
);
