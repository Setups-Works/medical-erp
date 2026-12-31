"use client";

import { useState } from "react";
import { Badge, Callout, Card, DataTable, DatePicker, Field, PageHeader, formatMoney, isoDateInZone, type TableColumn } from "@marunthagam/ui";
import type { TrialRow } from "@marunthagam/api-client";
import { problemMessage } from "@/lib/problem";
import { StatementActions } from "@/features/finalAccounts/components/StatementActions";
import { useTrialBalance } from "../booksQueries";
import { BooksGate } from "./BooksGate";

/** /finance/trial-balance (ACC-08): every ledger the books have touched, its balance as Dr or Cr, and whether the two sides agree. */
export function TrialBalanceScreen() {
  const [asOn, setAsOn] = useState(() => isoDateInZone("Asia/Kolkata"));
  const trial = useTrialBalance(asOn);
  const d = trial.data;
  const columns: TableColumn<TrialRow>[] = [
    { key: "code", header: "Code", cell: (r) => r.code },
    { key: "name", header: "Ledger", cell: (r) => r.name },
    { key: "kind", header: "Kind", cell: (r) => r.kind },
    { key: "dr", header: "Debit", numeric: true, cell: (r) => (r.debit ? formatMoney(r.debit) : "") },
    { key: "cr", header: "Credit", numeric: true, cell: (r) => (r.credit ? formatMoney(r.credit) : "") },
  ];
  return (
    <div className="flex flex-col gap-4" data-testid="trial-balance">
      <PageHeader eyebrow="Finance" title="Trial balance" description="Every ledger the books have touched, as it stands on a day. Debit and credit must agree." className="mb-0" />
      <BooksGate>
        <Card className="flex flex-wrap items-end gap-4">
          <Field label="As on">
            <DatePicker value={asOn} onChange={setAsOn} />
          </Field>
          {d && <Badge tint={d.balanced ? "green" : "red"}><span data-testid="trial-state">{d.balanced ? "Balanced" : "Does not balance"}</span></Badge>}
        </Card>
        <StatementActions name="trial-balance.csv" rows={d && [["Code", "Ledger", "Kind", "Debit", "Credit"], ...(d.rows ?? []).map((r) => [r.code ?? "", r.name ?? "", r.kind ?? "", r.debit ?? "", r.credit ?? ""])]} />
        {trial.isError && <Callout tone="critical">{problemMessage(trial.error, "Couldn't load the trial balance.")}</Callout>}
        <DataTable label="Trial balance" rows={d?.rows ?? []} getKey={(r) => r.id ?? ""} columns={columns} loading={trial.isPending} emptyTitle="Nothing is posted on or before this day." data-testid="trial-table" />
        {d && d.rows && d.rows.length > 0 && (
          <Card className="ml-auto flex w-full max-w-xs flex-col gap-1">
            <div className="flex justify-between text-[13.5px]"><span className="text-ink-3">Total debit</span><span className="font-mono tabular-nums" data-testid="trial-debit">{formatMoney(d.totalDebit)}</span></div>
            <div className="flex justify-between text-[13.5px]"><span className="text-ink-3">Total credit</span><span className="font-mono tabular-nums" data-testid="trial-credit">{formatMoney(d.totalCredit)}</span></div>
          </Card>
        )}
      </BooksGate>
    </div>
  );
}
