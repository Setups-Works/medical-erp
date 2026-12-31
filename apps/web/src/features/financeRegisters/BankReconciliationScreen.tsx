"use client";

import { useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { Button, Callout, Card, Field, Input, Select, formatDate, formatMoney } from "@marunthagam/ui";
import { useBankDashboard, useBankEntries } from "@/features/finance/booksQueries";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { RegisterPage } from "./RegisterPage";
import { matchStatement, parseStatement } from "./statement";

/** /finance/bank-reconciliation (ACC-07): match an imported statement with the uncleared bank entries. */
export function BankReconciliationScreen() {
  return (
    <RegisterPage title="Bank reconciliation" description="Import a bank statement and mark the matching entries as cleared.">
      {() => <Body />}
    </RegisterPage>
  );
}

const amount = (paise: bigint) => {
  const n = paise < 0n ? -paise : paise;
  return `${paise < 0n ? "-" : ""}${n / 100n}.${String(n % 100n).padStart(2, "0")}`;
};

function Body() {
  const canClear = usePermissions().has("accounting.bankclear.manage");
  const dashboard = useBankDashboard();
  const [ledgerId, setLedgerId] = useState("");
  const [statement, setStatement] = useState<ReturnType<typeof parseStatement> | null>(null);
  const [message, setMessage] = useState("");
  const [failure, setFailure] = useState("");
  const [busy, setBusy] = useState(false);
  const client = useQueryClient();
  const entries = useBankEntries(ledgerId, false, 0);
  const result = statement && ledgerId ? matchStatement(statement.lines, entries.data?.items ?? []) : null;
  const account = dashboard.data?.accounts?.find((a) => a.ledgerId === ledgerId);

  async function load(file: File | undefined) {
    setMessage("");
    setStatement(file ? parseStatement(await file.text()) : null);
  }
  async function clear() {
    if (!result) return;
    setBusy(true);
    setFailure("");
    try {
      // One call per statement date: each entry is cleared on the date the bank shows it.
      for (const date of new Set(result.matches.map((m) => m.line.date))) {
        await api.post("/api/v1/accounting/bank-entries/clear", { body: { clearedOn: date, entryIds: result.matches.filter((m) => m.line.date === date).map((m) => m.entryId) } });
      }
      setMessage(`${result.matches.length} entries marked as cleared.`);
      setStatement(null);
    } catch (error) {
      setFailure(problemMessage(error, "Couldn’t mark them cleared."));
    } finally {
      await client.invalidateQueries({ queryKey: keys.books.all });
      setBusy(false);
    }
  }
  return (
    <>
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Bank account">
          <Select value={ledgerId} onValueChange={setLedgerId} placeholder="Choose" options={(dashboard.data?.accounts ?? []).map((a) => ({ value: a.ledgerId ?? "", label: a.name ?? "" }))} />
        </Field>
        <Field label="Statement (CSV)" hint="Columns: date, amount, description. Money out is negative.">
          <Input type="file" accept=".csv,text/csv" onChange={(e) => void load(e.target.files?.[0])} />
        </Field>
      </div>
      {account && <p className="text-[13px] text-ink">Cleared balance in your books: {formatMoney(account.clearedBalance?.amount)} {account.clearedBalance?.side} · {account.unreconciledCount} waiting</p>}
      {message && <Callout>{message}</Callout>}
      {failure && <Callout tone="critical">{failure}</Callout>}
      {statement && statement.bad.length > 0 && <Callout tone="warning">These rows could not be read: {statement.bad.join(", ")}.</Callout>}
      {(entries.data?.totalPages ?? 0) > 1 && <Callout tone="warning">Only the first page of waiting entries is matched. Clear these, then import again.</Callout>}
      {result && (
        <Card className="flex flex-col gap-2 p-4" data-testid="reconcile-result">
          <p className="text-[13.5px] text-ink">{result.matches.length} matched · {result.unmatched.length} not matched</p>
          <ul className="divide-y divide-line text-[13px] text-ink">
            {[...result.matches.map((m) => ({ line: m.line, note: "matched" })), ...result.unmatched.map((line) => ({ line, note: "not matched" }))].map(({ line, note }) => (
              <li key={line.row} className="flex flex-wrap justify-between gap-2 py-1">
                <span>{formatDate(line.date)} · {line.description}</span>
                <span className="tabular-nums">{formatMoney(amount(line.paise))} · {note}</span>
              </li>
            ))}
          </ul>
          {canClear && (
            <div>
              <Button size="sm" loading={busy} disabled={result.matches.length === 0} onClick={clear}>Mark matched as cleared</Button>
            </div>
          )}
        </Card>
      )}
    </>
  );
}
