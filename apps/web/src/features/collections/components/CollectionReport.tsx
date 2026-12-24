"use client";

import { useState } from "react";
import { Button, Callout, DatePicker, Field, FilterBar, Progress, Skeleton, Table, TBody, Td, Th, THead, Tr, formatMoney } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useCollectionReport } from "../queries";

/** Assigned vs collected per salesman for the sheets dated in a range (default: this month). Cancelled sheets are left out. */
export function CollectionReport() {
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const report = useCollectionReport({ from: from || undefined, to: to || undefined });
  const r = report.data;
  return (
    <section className="flex flex-col gap-4" data-testid="col-report">
      <FilterBar canClear={Boolean(from || to)} onClear={() => { setFrom(""); setTo(""); }}>
        <Field label="Sheets from" optional><DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Start of this month" /></Field>
        <Field label="Sheets to" optional><DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Today" /></Field>
      </FilterBar>
      {report.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void report.refetch()}>Try again</Button>}>{problemMessage(report.error, "Couldn't load the report.")}</Callout>
      ) : !r ? (
        <Skeleton className="h-40" />
      ) : (r.rows ?? []).length === 0 ? (
        <p className="text-[13.5px] text-ink-3" data-testid="col-report-empty">No collection sheets in this period.</p>
      ) : (
        <>
          <p className="text-[13.5px] text-ink-2" data-testid="col-report-total">
            Assigned {formatMoney(r.assigned)} · collected {formatMoney(r.collected)} · still to collect {formatMoney(r.remaining)} ({r.percent}% collected)
          </p>
          <Table aria-label="Assigned and collected by collector" data-testid="col-report-rows">
            <THead>
              <tr>
                <Th>Collector</Th>
                <Th numeric>Sheets</Th>
                <Th numeric>Bills</Th>
                <Th numeric>Assigned</Th>
                <Th numeric>Collected</Th>
                <Th numeric>Left</Th>
                <Th>Collected</Th>
              </tr>
            </THead>
            <TBody>
              {(r.rows ?? []).map((row) => (
                <Tr key={row.salesmanId} data-testid="col-report-row">
                  <Td>{row.salesmanName}</Td>
                  <Td numeric>{row.sheets}</Td>
                  <Td numeric>{row.bills}</Td>
                  <Td numeric>{formatMoney(row.assigned)}</Td>
                  <Td numeric>{formatMoney(row.collected)}</Td>
                  <Td numeric>{formatMoney(row.remaining)}</Td>
                  <Td><span className="flex items-center gap-2"><Progress value={row.percent ?? 0} label={`${row.salesmanName} collected ${row.percent}%`} className="w-24" /><span className="text-[12.5px] text-ink-3">{row.percent}%</span></span></Td>
                </Tr>
              ))}
            </TBody>
          </Table>
        </>
      )}
    </section>
  );
}
