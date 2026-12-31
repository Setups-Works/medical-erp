"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { FinancialYear } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, Field, Input, ReportPage, Skeleton, formatDate, formatMoney } from "@marunthagam/ui";
import { yearCloseForm, yearReopenForm } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useCloseYear, useFinancialYears, useReopenYear, useStartNextYear } from "../queries";
import { YearClosingSheet } from "./YearClosingSheet";

/**
 * Financial year closing (/finance/year-closing, PLT-04): the financial years of each company, starting the next one, closing a year that has ended (after the next year exists
 * and every earlier year is closed) and what the closing carried forward: ledger balances, the year's income, expense and net profit, and the stock on the last day. Closing locks the
 * year's dates against posting; reopening needs its own permission and a reason. Needs accounting.yearclose.view; starting and closing need .manage; reopening needs .reopen.
 */
export function YearClosingScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("accounting.yearclose.view");
  const canManage = permissions.has("accounting.yearclose.manage");
  const canReopen = permissions.has("accounting.yearclose.reopen");
  const years = useFinancialYears(canView);
  const start = useStartNextYear();
  const [closing, setClosing] = useState<FinancialYear | null>(null);
  const [reopening, setReopening] = useState<FinancialYear | null>(null);
  const [viewing, setViewing] = useState<string | null>(null);
  const header = { eyebrow: "Finance", title: "Financial year closing", description: "Close a year that has ended and carry its balances and stock forward." };
  if (!permissions.isPending && !canView) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see financial years. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  const d = years.data;
  return (
    <ReportPage {...header}>
      <div className="flex flex-col gap-3" data-testid="year-closing">
        {years.isError ? <Callout tone="critical">{problemMessage(years.error, "Couldn’t load the financial years.")}</Callout> : years.isPending ? <Skeleton className="h-32" /> : (
          <>
            {(d?.companies ?? []).map((c) => (
              <Card key={c.id} className="flex flex-wrap items-center justify-between gap-3 p-3.5" data-testid="year-company">
                <span className="text-[13.5px] font-medium text-ink">{c.name}</span>
                {canManage && <Button size="sm" variant="outline" disabled={!c.canStartNext} loading={start.isPending} onClick={() => start.mutate(c.id ?? "", { onSuccess: () => toast.success("Next financial year started."), onError: (e) => toast.error(problemMessage(e, "Couldn’t start the next year.")) })} data-testid="year-start">Start next year</Button>}
                {!c.canStartNext && <span className="basis-full text-[12.5px] text-ink-3">{c.startNextBlocker}</span>}
              </Card>
            ))}
            <ul className="flex flex-col divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]" data-testid="year-list">
              {(d?.items ?? []).map((y) => (
                <li key={y.id} className="flex flex-col gap-1 px-4 py-3" data-testid="year-row">
                  <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
                    <span className="min-w-0 flex-1 basis-56 text-[13.5px] text-ink"><span className="font-medium">{formatDate(y.startDate ?? "")} to {formatDate(y.endDate ?? "")}</span> · {y.companyName}</span>
                    <Badge tint={y.status === "CLOSED" ? "slate" : y.ended ? "amber" : "green"}>{y.status === "CLOSED" ? "Closed" : y.ended ? "Ended, open" : "Running"}</Badge>
                    {y.status === "CLOSED" && <Button size="sm" variant="outline" onClick={() => setViewing(y.id ?? null)} data-testid="year-view">Carry-forward</Button>}
                    {canManage && y.status === "OPEN" && <Button size="sm" disabled={!y.canClose} onClick={() => setClosing(y)} data-testid="year-close">Close year</Button>}
                    {canReopen && y.status === "CLOSED" && <Button size="sm" variant="outline" disabled={!y.canReopen} onClick={() => setReopening(y)} data-testid="year-reopen">Reopen</Button>}
                  </div>
                  {y.status === "OPEN" && y.closeBlocker && <p className="text-[12.5px] text-ink-3" data-testid="year-blocker">{y.closeBlocker}</p>}
                  {y.closing && y.status === "CLOSED" && <p className="text-[12.5px] tabular-nums text-ink-2">Income {formatMoney(y.closing.income)} · Expense {formatMoney(y.closing.expense)} · Net profit {formatMoney(y.closing.netProfit)} · Stock {formatMoney(y.closing.stockValue)}</p>}
                  {y.closing?.status === "REOPENED" && <p className="text-[12.5px] text-ink-3">Reopened: {y.closing.reopenReason}</p>}
                </li>
              ))}
            </ul>
          </>
        )}
      </div>
      <FormSheet open={closing !== null} title="Close the financial year" onClose={() => setClosing(null)}>{closing && <CloseForm year={closing} onDone={() => setClosing(null)} />}</FormSheet>
      <FormSheet open={reopening !== null} title="Reopen the financial year" onClose={() => setReopening(null)}>{reopening && <ReopenForm year={reopening} onDone={() => setReopening(null)} />}</FormSheet>
      <YearClosingSheet id={viewing} onClose={() => setViewing(null)} />
    </ReportPage>
  );
}

function CloseForm({ year, onDone }: { year: FinancialYear; onDone: () => void }) {
  const close = useCloseYear();
  const [note, setNote] = useState("");
  const [error, setError] = useState<string | null>(null);
  const submit = () => {
    const check = yearCloseForm.safeParse({ note });
    if (!check.success) return setError(check.error.issues[0]?.message ?? "Check the note.");
    setError(null);
    close.mutate({ id: year.id ?? "", version: year.version ?? 0, note: note.trim() || undefined }, { onSuccess: () => { toast.success("Financial year closed."); onDone(); }, onError: (e) => setError(problemMessage(e, "Couldn’t close the year.")) });
  };
  return (
    <div className="flex flex-col gap-4" data-testid="year-close-form">
      {error && <Callout tone="critical" data-testid="year-close-error">{error}</Callout>}
      <p className="text-[13px] text-ink-2">{formatDate(year.startDate ?? "")} to {formatDate(year.endDate ?? "")}: the ledger balances, the year&rsquo;s profit and the stock on the last day are recorded, and the year&rsquo;s dates are locked against posting. You can reopen it later with a reason.</p>
      <Field label="Note" optional><Input value={note} onChange={(e) => setNote(e.target.value)} maxLength={200} data-testid="year-close-note" /></Field>
      <div className="flex justify-end"><Button onClick={submit} loading={close.isPending} data-testid="year-close-save">Close year</Button></div>
    </div>
  );
}

function ReopenForm({ year, onDone }: { year: FinancialYear; onDone: () => void }) {
  const reopen = useReopenYear();
  const [reason, setReason] = useState("");
  const [error, setError] = useState<string | null>(null);
  const submit = () => {
    const check = yearReopenForm.safeParse({ reason });
    if (!check.success) return setError(check.error.issues[0]?.message ?? "Say why.");
    setError(null);
    reopen.mutate({ id: year.id ?? "", version: year.version ?? 0, reason: reason.trim() }, { onSuccess: () => { toast.success("Financial year reopened."); onDone(); }, onError: (e) => setError(problemMessage(e, "Couldn’t reopen the year.")) });
  };
  return (
    <div className="flex flex-col gap-4" data-testid="year-reopen-form">
      {error && <Callout tone="critical" data-testid="year-reopen-error">{error}</Callout>}
      <p className="text-[13px] text-ink-2">Reopening unlocks the dates of {formatDate(year.startDate ?? "")} to {formatDate(year.endDate ?? "")}. The reason is recorded.</p>
      <Field label="Reason" required><Input value={reason} onChange={(e) => setReason(e.target.value)} maxLength={200} autoFocus data-testid="year-reopen-reason" /></Field>
      <div className="flex justify-end"><Button onClick={submit} loading={reopen.isPending} data-testid="year-reopen-save">Reopen year</Button></div>
    </div>
  );
}
