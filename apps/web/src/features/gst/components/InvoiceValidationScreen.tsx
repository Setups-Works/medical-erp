"use client";

import { useEffect, useState } from "react";
import { isApiError, type InvoiceCheck } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, DatePicker, Field, FilterBar, Pagination, ReportPage, Segmented, Select, Skeleton, formatCount, formatDate, formatMoney, isoDateInZone, type DataColumn } from "@marunthagam/ui";
import { validationRangeForm } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { VALIDATION_PAGE_SIZE, useInvoiceChecks, useMastersCheck, type ValidationFilter } from "../queries";
import { firstIssue, isValidationFilterProblem, monthStart, moreIssues, outcomeBadge, statusBadge, supplyLabel, type OutcomeChoice, type StatusChoice, type ValidationView } from "../validationUtils";
import { InvoiceCheckSheet } from "./InvoiceCheckSheet";
import { MastersCheckPanel } from "./MastersCheckPanel";

const PERMISSION = "taxation.settings.manage";
const BUSINESS_ZONE = "Asia/Kolkata";

const VIEW_OPTIONS = [
  { value: "INVOICES", label: "Invoices" },
  { value: "MASTERS", label: "Masters" },
] as const;
const STATUS_OPTIONS = [
  { value: "OPEN", label: "Draft + posted" },
  { value: "DRAFT", label: "Draft" },
  { value: "POSTED", label: "Posted" },
  { value: "REVERSED", label: "Reversed" },
] as const;
const OUTCOME_OPTIONS = [
  { value: "ALL", label: "All results" },
  { value: "ERRORS", label: "With errors" },
  { value: "WARNINGS", label: "Warnings only" },
  { value: "CLEAN", label: "OK" },
] as const;

const NUM = "text-right font-mono tabular-nums";

function OutcomeBadge({ c }: { c: InvoiceCheck }) {
  const o = outcomeBadge(c);
  return <Badge tint={o.tint}>{o.label}</Badge>;
}

function StatusBadge({ c }: { c: InvoiceCheck }) {
  const s = statusBadge(c.status);
  return <Badge tint={s.tint}>{s.label}</Badge>;
}

function Problem({ c }: { c: InvoiceCheck }) {
  const first = firstIssue(c);
  if (!first) return <span className="text-ink-3">No problems</span>;
  return (
    <span className="flex min-w-0 flex-col">
      <span className="truncate">{first}</span>
      {moreIssues(c) && <span className="text-[12px] text-ink-3">{moreIssues(c)}</span>}
    </span>
  );
}

const COLUMNS: DataColumn<InvoiceCheck>[] = [
  { id: "result", header: "Result", track: "104px", cell: (c) => <OutcomeBadge c={c} /> },
  { id: "date", header: "Date", track: "96px", cell: (c) => formatDate(c.docDate) },
  { id: "no", header: "Our no.", track: "156px", cell: (c) => <span className="font-mono whitespace-nowrap">{c.docNo}</span> },
  {
    id: "supplier",
    header: "Supplier",
    track: "minmax(0,1.2fr)",
    cell: (c) => (
      <span className="flex min-w-0 flex-col">
        <span className="truncate">{c.supplierName}</span>
        <span className="truncate text-[12px] text-ink-3">{supplyLabel(c.supplyType)}</span>
      </span>
    ),
  },
  { id: "status", header: "Status", track: "88px", cell: (c) => <StatusBadge c={c} /> },
  { id: "problem", header: "Problem", track: "minmax(0,2fr)", cell: (c) => <Problem c={c} /> },
  { id: "total", header: "Total", track: "112px", className: NUM, cell: (c) => formatMoney(c.grandTotal) },
];

/** Two lines per invoice on a phone: the result and who, then the first problem. */
function InvoiceCard({ c }: { c: InvoiceCheck }) {
  return (
    <>
      <span className="flex items-center justify-between gap-2">
        <span className="min-w-0 truncate font-medium text-ink">{c.supplierName}</span>
        <OutcomeBadge c={c} />
      </span>
      <span className="text-[12.5px] text-ink-3">
        <span className="font-mono">{c.docNo}</span> · {formatDate(c.docDate)} · {statusBadge(c.status).label} · <span className="font-mono tabular-nums">{formatMoney(c.grandTotal)}</span>
      </span>
      {firstIssue(c) && <span className="line-clamp-2 text-[12.5px] text-ink-2">{firstIssue(c)}</span>}
    </>
  );
}

/**
 * Invoice validation (/gst/validation, GST-11): GST field checks of purchase invoices before or after posting, and of
 * the masters they lean on. Per invoice: supplier GSTIN and state, CGST + SGST or IGST by place of supply, every line's
 * HSN and rate against GST configuration on the supplier's invoice date, tax and totals arithmetic. Read-only. Problems
 * come first. Needs taxation.settings.manage; the API checks every call. Sales invoices join when sales exist.
 */
export function InvoiceValidationScreen() {
  const permissions = usePermissions();
  const today = isoDateInZone(BUSINESS_ZONE);
  const [view, setView] = useState<ValidationView>("INVOICES");
  const [from, setFrom] = useState(() => monthStart(today));
  const [to, setTo] = useState(today);
  const [status, setStatus] = useState<StatusChoice>("OPEN");
  const [outcome, setOutcome] = useState<OutcomeChoice>("ALL");
  const [page, setPage] = useState(0);
  const [openId, setOpenId] = useState<string | null>(null);

  const range = validationRangeForm.safeParse({ from, to });
  const rangeError = range.success ? undefined : range.error.issues[0]?.message;
  const filter: ValidationFilter = { from, to, status: status === "OPEN" ? undefined : status, outcome: outcome === "ALL" ? undefined : outcome };
  const invoices = useInvoiceChecks(filter, page, view === "INVOICES" && range.success);
  const masters = useMastersCheck(view === "MASTERS");
  const active = view === "INVOICES" ? invoices : masters;
  const denied = (!permissions.isPending && !permissions.isError && !permissions.has(PERMISSION)) || (active.isError && isApiError(active.error) && active.error.status === 403);

  useEffect(() => setPage(0), [from, to, status, outcome]);

  const header = { eyebrow: "GST", title: "Invoice validation" } as const;
  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to check invoices for GST. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  const changed = from !== monthStart(today) || to !== today || status !== "OPEN" || outcome !== "ALL";
  const clear = () => {
    setFrom(monthStart(today));
    setTo(today);
    setStatus("OPEN");
    setOutcome("ALL");
  };

  const filters = (
    <div className="flex flex-col gap-3">
      <Segmented aria-label="View" value={view} onValueChange={(v) => setView(v as ValidationView)} options={VIEW_OPTIONS} />
      {view === "INVOICES" && (
        <FilterBar onClear={clear} canClear={changed} data-testid="validation-filters">
          <Field label="From">
            <DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Pick a date" />
          </Field>
          <Field label="To" error={from && to ? rangeError : undefined}>
            <DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Pick a date" />
          </Field>
          <Field label="Status">
            <Select value={status} onValueChange={(v) => setStatus(v as StatusChoice)} options={STATUS_OPTIONS} />
          </Field>
          <Field label="Result">
            <Select value={outcome} onValueChange={(v) => setOutcome(v as OutcomeChoice)} options={OUTCOME_OPTIONS} />
          </Field>
        </FilterBar>
      )}
    </div>
  );

  const summary = invoices.data?.summary;
  const figures =
    view === "INVOICES" && summary && range.success
      ? [
          { label: "Invoices checked", value: formatCount(summary.checked ?? 0) },
          { label: "With errors", value: formatCount(summary.withErrors ?? 0), hint: "Fix before filing" },
          { label: "Warnings only", value: formatCount(summary.warningsOnly ?? 0) },
          { label: "OK", value: formatCount(summary.clean ?? 0) },
        ]
      : undefined;

  const retry = (
    <Button variant="outline" size="sm" onClick={() => void active.refetch()} data-testid="validation-retry">
      Try again
    </Button>
  );

  let body: React.ReactNode;
  if (view === "MASTERS") {
    body = masters.isError ? (
      <Callout tone="critical" action={retry}>
        {problemMessage(masters.error, "Couldn't check the masters.")}
      </Callout>
    ) : masters.data ? (
      <MastersCheckPanel data={masters.data} />
    ) : (
      <Skeleton className="h-40" />
    );
  } else if (!range.success) {
    body = <Callout tone="info">{rangeError ?? "Pick the dates to check."}</Callout>;
  } else if (invoices.isError) {
    body = (
      <Callout tone={isApiError(invoices.error) && isValidationFilterProblem(invoices.error.code) ? "warning" : "critical"} action={retry}>
        {isApiError(invoices.error) && isValidationFilterProblem(invoices.error.code) ? problemMessage(invoices.error) : problemMessage(invoices.error, "Couldn't check the invoices.")}
      </Callout>
    );
  } else {
    body = (
      <DataList
        items={invoices.data?.items ?? []}
        getKey={(c) => c.id ?? c.docNo ?? ""}
        columns={COLUMNS}
        stacked={(c) => <InvoiceCard c={c} />}
        onSelect={(c) => setOpenId(c.id ?? null)}
        selectedKey={openId}
        loading={invoices.isPending}
        emptyTitle={outcome !== "ALL" || status !== "OPEN" ? "No invoices match." : "No purchase invoices in these dates."}
        data-testid="validation-invoices"
      />
    );
  }

  return (
    <ReportPage
      {...header}
      description="Checks GSTIN, state, HSN, rate and tax amounts on purchase invoices before they are posted or filed, and the masters they depend on."
      filters={filters}
      figures={figures}
      footer={
        view === "INVOICES" && range.success ? (
          <Pagination page={page} size={VALIDATION_PAGE_SIZE} totalItems={invoices.data?.totalItems ?? 0} totalPages={invoices.data?.totalPages ?? 0} onPageChange={setPage} busy={invoices.isFetching} noun="invoices" />
        ) : undefined
      }
    >
      {body}
      {view === "INVOICES" && <InvoiceCheckSheet id={openId} onClose={() => setOpenId(null)} />}
    </ReportPage>
  );
}
