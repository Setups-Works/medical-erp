/** @jsxImportSource react */
// Printed papers stay in English (PLT-18, ADR-0025).
"use client";

import { useEffect, useState } from "react";
import { toast } from "sonner";
import { scheduleRegisterFilter } from "@marunthagam/validation";
import { Button, Callout, DatePicker, Field, FilterBar, Icon, Pagination, ReportPage, SearchInput, Select, formatDateLong } from "@marunthagam/ui";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { REGISTER_PAGE_SIZES, printSubtitle, purposeLabel } from "../register";
import { useRegisterCsv, useRegisterEntries, useRegisterOptions } from "../queries";
import { RegisterTable } from "./RegisterTable";
import { ScheduleXRecords } from "./ScheduleXRecords";

const VIEW = "compliance.register.view";
const ALL = "ALL";

/**
 * Configured schedule register (/compliance/registers and /compliance/registers/h1): a read-only view of captured
 * prescriptions, printable and downloadable as CSV. Counter billing does not exist yet, so nothing here comes from sales.
 * Schedule X shares this captured-prescription view; duplicate-copy enforcement and state-specific NDPS formats are not
 * confirmed. The schedules, branches, limits and access purposes come from the API. Patient names are shown, so every
 * read is logged with a purpose; the page says so. Keyboard: "/" focuses search.
 */
export function ScheduleRegisterScreen({
  title = "Schedule H / H1 register",
  description = "The register of Schedule H and H1 supplies, read from your captured prescriptions.",
  fixedSchedule,
}: {
  fixedSchedule?: string;
  title?: string;
  description?: string;
} = {}) {
  const permissions = usePermissions();
  const allowed = permissions.has(VIEW);
  const denied = !permissions.isPending && !permissions.isError && !allowed;
  const options = useRegisterOptions(allowed);
  const limits = options.data?.limits;
  const [purposeChoice, setPurposeChoice] = useState("");
  const [scheduleChoice, setScheduleChoice] = useState("");
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [branch, setBranch] = useState(ALL);
  const [search, setSearch] = useState("");
  const [size, setSize] = useState<number>(REGISTER_PAGE_SIZES[0]);
  const [page, setPage] = useState(0);
  const csv = useRegisterCsv();
  const q = useDebouncedValue(search);
  const purpose = purposeChoice || options.data?.defaultPurpose || "";
  const schedule = fixedSchedule ?? (scheduleChoice || options.data?.defaultSchedule || "");
  const typing = search.trim() !== q.trim();

  // While this screen is open the browser's Print command prints just the register (see globals.css).
  useEffect(() => {
    document.body.dataset.printRegister = "true";
    return () => {
      delete document.body.dataset.printRegister;
    };
  }, []);

  const parsed = scheduleRegisterFilter({ searchMinChars: limits?.searchMinChars ?? 2, maxRangeDays: limits?.maxRangeDays ?? 1096 }).safeParse({ purpose, schedule, from, to, branchId: branch === ALL ? "" : branch, q });
  const problem = parsed.success ? null : (parsed.error.issues[0]?.message ?? null);
  const filter = parsed.success ? { purpose, schedule, from: from || undefined, to: to || undefined, branchId: parsed.data.branchId || undefined, q: parsed.data.q || undefined } : null;
  const pageSize = Math.min(size, limits?.maxPageSize ?? size);
  const entries = useRegisterEntries(filter ?? { purpose, schedule }, page, pageSize, allowed && Boolean(options.data) && filter !== null && !typing);

  const header = { eyebrow: "Compliance", title, description };
  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see the Schedule register. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  const reset = <T,>(set: (v: T) => void) => (v: T) => {
    set(v);
    setPage(0);
  };
  const scheduleOptions = (options.data?.schedules ?? []).flatMap((s) => (s.code && s.label ? [{ value: s.code, label: s.label }] : []));
  const scheduleLabel = scheduleOptions.find((s) => s.value === schedule)?.label ?? schedule;
  const branchName = options.data?.branches?.find((b) => b.id === branch)?.name;
  const rows = entries.data?.items ?? [];
  const filtered = Boolean(q.trim() || from || to || branch !== ALL);
  const noSchedules = Boolean(options.data) && scheduleOptions.length === 0;
  const download = () =>
    filter &&
    csv.mutate(filter, {
      onSuccess: (name) => toast.success(`Downloaded ${name}.`),
      onError: (error) => toast.error(problemMessage(error, "Couldn't download the register. Try again.")),
    });

  const filters = (
    <div className="flex flex-col gap-3">
      <FilterBar
        data-testid="register-filters"
        onClear={() => {
          setFrom("");
          setTo("");
          setBranch(ALL);
          setSearch("");
          setPage(0);
        }}
        canClear={filtered || Boolean(search)}
      >
        <Field label="Schedule">
          <Select value={schedule} onValueChange={reset(setScheduleChoice)} options={scheduleOptions} placeholder="Choose a schedule" aria-label="Schedule" />
        </Field>
        <Field label="From">
          <DatePicker value={from} onChange={reset(setFrom)} max={to || undefined} placeholder="Any date" />
        </Field>
        <Field label="To">
          <DatePicker value={to} onChange={reset(setTo)} min={from || undefined} placeholder="Any date" />
        </Field>
        <Field label="Branch">
          <Select value={branch} onValueChange={reset(setBranch)} options={[{ value: ALL, label: "All my branches" }, ...(options.data?.branches ?? []).flatMap((b) => (b.id && b.name ? [{ value: b.id, label: b.name }] : []))]} aria-label="Branch" />
        </Field>
        <Field label="Why are you opening this?" hint="Saved in the access log with your name.">
          <Select value={purpose} onValueChange={reset(setPurposeChoice)} options={(options.data?.accessPurposes ?? []).map((v) => ({ value: v, label: purposeLabel(v) }))} placeholder="Choose a purpose" aria-label="Purpose" />
        </Field>
        <Field label="Rows per page">
          <Select value={String(pageSize)} onValueChange={(v) => { setSize(Number(v)); setPage(0); }} options={REGISTER_PAGE_SIZES.filter((n) => n <= (limits?.maxPageSize ?? 100)).map((n) => ({ value: String(n), label: String(n) }))} aria-label="Rows per page" />
        </Field>
      </FilterBar>
      <div className="sm:w-[380px]">
        <SearchInput value={search} onChange={reset(setSearch)} placeholder="Search drug name or Rx number" label="Search the register" data-testid="register-search" />
      </div>
      {problem && !typing && (
        <p role="alert" className="text-[12.5px] text-critical" data-testid="register-problem">
          {problem}
        </p>
      )}
    </div>
  );

  const actions = (
    <>
      <Button variant="outline" size="sm" onClick={() => window.print()} disabled={rows.length === 0} data-testid="register-print">
        <Icon name="printer" />
        Print
      </Button>
      <Button variant="outline" size="sm" onClick={download} loading={csv.isPending} disabled={!filter || noSchedules} data-testid="register-csv" data-nav="export">
        <Icon name="download" />
        Download CSV
      </Button>
    </>
  );

  const body = entries.isError ? (
    <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void entries.refetch()} data-testid="register-retry">Try again</Button>}>
      {problemMessage(entries.error, "Couldn't load the register.")}
    </Callout>
  ) : entries.isPending && filter && !noSchedules ? (
    <div className="flex flex-col gap-2" aria-busy="true" aria-label="Loading">
      {[0, 1, 2, 3].map((i) => (
        <div key={i} className="h-10 animate-pulse rounded-ctl bg-hover" />
      ))}
    </div>
  ) : rows.length === 0 ? (
    <div data-testid="register-empty" className="flex flex-col items-center gap-1 rounded-tile py-10 text-center text-[13.5px] text-ink-3 shadow-[inset_0_0_0_1px_var(--line)]">
      <p className="font-medium text-ink">{noSchedules ? "No register schedules are set up." : filtered ? "No entries match." : `No ${scheduleLabel} entries yet.`}</p>
      {!noSchedules && !filtered && <p>Capture a prescription for this schedule and it appears here.</p>}
    </div>
  ) : (
    <section className="register-print flex flex-col gap-2" aria-label="Register to print">
      <div className="hidden flex-col gap-1 print:flex">
        <p className="text-[16px] font-semibold text-ink">Schedule register</p>
        <p className="text-[12px] text-ink-2">{printSubtitle(scheduleLabel, from, to, branchName)}</p>
        <p className="text-[11px] text-ink-3">Built from captured prescriptions, not from sales. State and narcotic register formats are not confirmed. Printed {formatDateLong(new Date().toISOString().slice(0, 10))}.</p>
      </div>
      <RegisterTable rows={rows} />
    </section>
  );

  return (
    <ReportPage
      {...header}
      actions={actions}
      filters={filters}
      footer={<Pagination page={page} size={pageSize} totalItems={entries.data?.totalItems ?? 0} totalPages={entries.data?.totalPages ?? 0} onPageChange={setPage} busy={entries.isFetching} noun="entries" />}
    >
      <div className="flex flex-col gap-2" data-testid="register-notes">
        <Callout tone="warning">Entries come from captured prescriptions. The bill number appears once the prescription is linked to its sale. State and narcotic register formats are not confirmed.</Callout>
        {schedule === "X" && <Callout tone="warning" data-testid="register-x-limits">Schedule X: record each duplicate prescription copy below. State register formats are not confirmed, so check yours with your drug inspector.</Callout>}
        <Callout tone="info">Opening this register shows patient names and addresses, so every page you view and every download is logged with your name and the purpose you chose.</Callout>
      </div>
      {options.isError && <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void options.refetch()}>Try again</Button>}>{problemMessage(options.error, "Couldn't load the register choices.")}</Callout>}
      {entries.data && rows.length > 0 && (
        <p className="text-[12.5px] text-ink-3" data-testid="register-summary">
          {entries.data.totalItems} {entries.data.totalItems === 1 ? "entry" : "entries"} match. This page shows {entries.data.summary?.entries ?? rows.length} with {entries.data.summary?.lines ?? 0} drug lines. Newest prescription date first.
        </p>
      )}
      {body}
      {schedule === "X" && <ScheduleXRecords />}
      <p className="text-[12.5px] text-ink-3">
        Read only: to correct an entry, correct its prescription. &ldquo;Keep until&rdquo; is the prescription date plus the retention years set for the schedule; nothing is deleted automatically. Print shows the entries on this page; Download CSV has every match.
      </p>
    </ReportPage>
  );
}
