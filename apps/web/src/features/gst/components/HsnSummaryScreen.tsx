"use client";

import { useState } from "react";
import Link from "next/link";
import { isApiError, type HsnSummaryRow } from "@marunthagam/api-client";
import { Badge, Button, Callout, DatePicker, Field, FilterBar, Icon, ReportPage, Select, Table, TBody, Td, Th, THead, Tr, formatCount, formatMoney, isoDateInZone } from "@marunthagam/ui";
import { hsnSummaryRangeForm } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useHsnSummary, useHsnSummaryOptions, type HsnSummaryFilter } from "../queries";
import { branchStillValid, branchesFor, defaultRange, isHsnFilterProblem, missingHsnMessage, qtyText, unitText } from "../hsnSummaryUtils";

const PERMISSION = "taxation.report.view";
const BUSINESS_ZONE = "Asia/Kolkata";
/** Select cannot hold an empty value, so "everything" is this marker on screen and an omitted parameter on the wire. */
const ALL = "ALL";
const MEDICINES_HREF = "/masters/items/";

const rowKey = (r: HsnSummaryRow) => `${r.hsn ?? "none"}|${r.unitCode ?? ""}|${r.rate}`;

/**
 * HSN summary (/gst/hsn-summary, GST-02): the outward supplies of a period grouped the way GSTR-1 table 12 groups them,
 * by HSN, unit and GST rate. A read-only summary for review: Marunthagam prepares GST data, it does not file returns. Only
 * posted sales invoices count; credit notes / returns and purchases are not included yet. Lines whose medicine has no HSN
 * form a highlighted row so they can be fixed on the medicine. Needs taxation.report.view; the API checks every call.
 * The window limit comes from the API's options, not from this file.
 */
export function HsnSummaryScreen() {
  const permissions = usePermissions();
  const options = useHsnSummaryOptions();
  const [initial] = useState(() => defaultRange(isoDateInZone(BUSINESS_ZONE)));
  const [from, setFrom] = useState(initial.from);
  const [to, setTo] = useState(initial.to);
  const [companyId, setCompanyId] = useState("");
  const [branchId, setBranchId] = useState("");
  const [applied, setApplied] = useState<HsnSummaryFilter>(initial);
  const [error, setError] = useState<string | undefined>();

  const companies = options.data?.companies ?? [];
  const branches = options.data?.branches ?? [];
  const maxDays = options.data?.maxDays;
  const report = useHsnSummary(applied, true);
  const denied = (!permissions.isPending && !permissions.isError && !permissions.has(PERMISSION)) || (report.isError && isApiError(report.error) && report.error.status === 403);

  const header = { eyebrow: "GST", title: "HSN summary" } as const;
  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see GST reports. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  const apply = () => {
    // Until the options arrive the window is unknown; the API refuses a too long one with the same words.
    const parsed = maxDays ? hsnSummaryRangeForm(maxDays).safeParse({ from, to }) : hsnSummaryRangeForm(Number.MAX_SAFE_INTEGER).safeParse({ from, to });
    if (!parsed.success) {
      setError(parsed.error.issues[0]?.message);
      return;
    }
    setError(undefined);
    setApplied({ from, to, companyId: companyId || undefined, branchId: branchId || undefined });
  };
  const onCompany = (value: string) => {
    const next = value === ALL ? "" : value;
    setCompanyId(next);
    if (!branchStillValid(branches, next, branchId)) setBranchId("");
  };

  const companyChoices = [{ value: ALL, label: "All companies" }, ...companies.map((c) => ({ value: c.id ?? "", label: c.name ?? "" }))];
  const branchChoices = [{ value: ALL, label: "All branches" }, ...branchesFor(branches, companyId).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))];

  const filters = (
    <FilterBar data-testid="hsn-filters">
      <Field label="From">
        <DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Pick a date" />
      </Field>
      <Field label="To" error={error}>
        <DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Pick a date" />
      </Field>
      <Field label="Company">
        <Select value={companyId || ALL} onValueChange={onCompany} options={companyChoices} />
      </Field>
      <Field label="Branch">
        <Select value={branchId || ALL} onValueChange={(v) => setBranchId(v === ALL ? "" : v)} options={branchChoices} />
      </Field>
      <Button onClick={apply} className="self-end justify-self-start md:w-auto" data-testid="hsn-apply">
        Apply
      </Button>
    </FilterBar>
  );

  const data = report.data;
  const totals = data?.totals;
  const figures = totals
    ? [
        { label: "Invoices", value: formatCount(totals.invoiceCount ?? 0), hint: "Posted only" },
        { label: "Lines", value: formatCount(totals.lineCount ?? 0) },
        { label: "Taxable value", value: formatMoney(totals.taxable) },
        { label: "Tax", value: formatMoney(totals.totalTax), hint: "CGST + SGST + IGST" },
      ]
    : undefined;

  const retry = (
    <Button variant="outline" size="sm" onClick={() => void report.refetch()} data-testid="hsn-retry">
      Try again
    </Button>
  );

  let body: React.ReactNode;
  if (report.isError) {
    const filterProblem = isApiError(report.error) && isHsnFilterProblem(report.error.code);
    body = (
      <Callout tone={filterProblem ? "warning" : "critical"} action={filterProblem ? undefined : retry}>
        {filterProblem ? problemMessage(report.error) : problemMessage(report.error, "Couldn't load the HSN summary.")}
      </Callout>
    );
  } else if (report.isPending) {
    body = (
      <div className="flex flex-col gap-2" aria-busy="true" aria-label="Loading">
        {[0, 1, 2, 3].map((i) => (
          <div key={i} className="h-10 animate-pulse rounded-ctl bg-hover" />
        ))}
      </div>
    );
  } else if (!data || (data.items ?? []).length === 0) {
    body = <div className="flex flex-col items-center gap-3 rounded-tile py-10 text-center text-[13.5px] text-ink-3 shadow-[inset_0_0_0_1px_var(--line)]">No posted invoices in this period.</div>;
  } else {
    const rows = data.items ?? [];
    body = (
      <Table aria-label="HSN summary" data-testid="hsn-table" className="min-w-[960px]">
        <THead>
          <tr>
            <Th>HSN</Th>
            <Th>Description</Th>
            <Th>Unit</Th>
            <Th numeric>Rate %</Th>
            <Th numeric>Qty</Th>
            <Th numeric>Taxable</Th>
            <Th numeric>CGST</Th>
            <Th numeric>SGST</Th>
            <Th numeric>IGST</Th>
            <Th numeric>Total value</Th>
          </tr>
        </THead>
        <TBody>
          {rows.map((r) => (
            <Tr key={rowKey(r)} className={r.missing ? "bg-side" : undefined} data-testid={r.missing ? "hsn-row-missing" : "hsn-row"}>
              <Td className="whitespace-nowrap">{r.missing ? <Badge tint="amber">No HSN</Badge> : <span className="font-mono">{r.hsn}</span>}</Td>
              <Td className="max-w-[240px] truncate">{r.description}</Td>
              <Td>{unitText(r.unitCode)}</Td>
              <Td numeric>{r.rate}</Td>
              <Td numeric>{qtyText(r.totalQty)}</Td>
              <Td numeric>{formatMoney(r.taxable)}</Td>
              <Td numeric>{formatMoney(r.cgst)}</Td>
              <Td numeric>{formatMoney(r.sgst)}</Td>
              <Td numeric>{formatMoney(r.igst)}</Td>
              <Td numeric>{formatMoney(r.totalValue)}</Td>
            </Tr>
          ))}
        </TBody>
        {totals && (
          <tfoot data-testid="hsn-totals">
            <tr className="border-t border-line bg-side font-medium">
              <Td colSpan={5}>Total</Td>
              <Td numeric>{formatMoney(totals.taxable)}</Td>
              <Td numeric>{formatMoney(totals.cgst)}</Td>
              <Td numeric>{formatMoney(totals.sgst)}</Td>
              <Td numeric>{formatMoney(totals.igst)}</Td>
              <Td numeric>{formatMoney(totals.totalValue)}</Td>
            </tr>
          </tfoot>
        )}
      </Table>
    );
  }

  const missing = totals?.missingHsnLines ?? 0;
  return (
    <ReportPage
      {...header}
      description="Sales of a period grouped by HSN, unit and GST rate, the way GSTR-1 table 12 groups them."
      filters={filters}
      figures={figures}
      footer={
        <div className="flex flex-col gap-1 text-[12.5px] text-ink-3" data-testid="hsn-notes">
          <p>This summary is for review. Marunthagam prepares GST data; it does not file returns.</p>
          <p>Not included yet: credit notes and returns, purchases. HSN is shown as saved on the medicine today.</p>
        </div>
      }
    >
      {missing > 0 && (
        <Callout
          tone="warning"
          action={
            <Link href={MEDICINES_HREF} className="inline-flex items-center gap-1 text-[13px] underline-offset-2 hover:underline">
              Open medicines
              <Icon name="arrow-right" />
            </Link>
          }
        >
          <span data-testid="hsn-missing-callout">{missingHsnMessage(missing)}</span>
        </Callout>
      )}
      {body}
    </ReportPage>
  );
}
