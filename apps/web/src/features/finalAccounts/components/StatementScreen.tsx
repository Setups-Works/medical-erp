"use client";

import { useState } from "react";
import type { FinalAccounts, FinalAccountsSide } from "@marunthagam/api-client";
import { Callout, DatePicker, Field, ReportPage, Skeleton } from "@marunthagam/ui";
import { finalAccountsPeriod } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useFinalAccounts } from "../queries";
import { BalanceSheet, Trading } from "./FinalAccountsScreen";
import { StatementActions } from "./StatementActions";

const side = (title: string, s: FinalAccountsSide | undefined) => [
  ...(s?.lines ?? []).map((l) => [title, l.label ?? "", l.amount ?? ""]),
  [title, "Total", s?.total ?? ""],
];

const rowsOf = (kind: "pl" | "balance", d: FinalAccounts) => [
  ["Side", "Head", "Amount"],
  ...(kind === "pl"
    ? [...side("Trading debit", d.tradingDebit), ...side("Trading credit", d.tradingCredit), ...side("Profit and loss debit", d.plDebit), ...side("Profit and loss credit", d.plCredit)]
    : [...side("Liabilities and capital", d.liabilities), ...side("Assets", d.assets)]),
];

/** /finance/profit-and-loss and /finance/balance-sheet (ACX-07, ACC-08). */
export function StatementScreen({ kind }: { kind: "pl" | "balance" }) {
  const permissions = usePermissions();
  const allowed = permissions.has("accounting.books.view");
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const check = finalAccountsPeriod.safeParse({ from, to });
  const rangeError = check.success ? undefined : check.error.issues[0]?.message;
  const q = useFinalAccounts(rangeError ? "" : from, rangeError ? "" : to, allowed);
  const d = q.data;
  const header = { eyebrow: "Finance", title: kind === "pl" ? "Profit & loss" : "Balance sheet", description: kind === "pl" ? "Trading and profit and loss accounts for a period, from your books." : "What the business owns and owes on the last day of the period." };
  if (!permissions.isPending && !allowed) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see the books. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  return (
    <ReportPage
      {...header}
      actions={<StatementActions name={kind === "pl" ? "profit-and-loss.csv" : "balance-sheet.csv"} rows={d && rowsOf(kind, d)} />}
      filters={
        <div className="flex flex-wrap items-end gap-3">
          {kind === "pl" && (
            <Field label="From" error={rangeError} optional>
              <DatePicker value={from || d?.from || ""} onChange={setFrom} max={to || undefined} placeholder="Start of the year" />
            </Field>
          )}
          <Field label={kind === "pl" ? "To" : "As on"} optional>
            <DatePicker value={to || d?.to || ""} onChange={setTo} min={from || undefined} placeholder="Today" />
          </Field>
        </div>
      }
    >
      {q.isError ? <Callout tone="critical">{problemMessage(q.error, "Couldn’t build the statement.")}</Callout> : !d ? <Skeleton className="h-64 w-full" /> : kind === "pl" ? <Trading d={d} /> : <BalanceSheet d={d} />}
      {d && (
        <ul className="mt-3 list-disc pl-5 text-[12.5px] text-ink-3">
          {(d.notes ?? []).map((n) => <li key={n}>{n}</li>)}
          <li>Not a statutory (Schedule III) format.</li>
        </ul>
      )}
    </ReportPage>
  );
}
