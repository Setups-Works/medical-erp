"use client";

import Link from "next/link";
import { useState } from "react";
import type { FinalAccounts, FinalAccountsLine, FinalAccountsSide } from "@marunthagam/api-client";
import { Badge, Callout, Card, DatePicker, Field, ReportPage, Skeleton, Tabs, TabsContent, TabsList, TabsTrigger, formatDate, formatMoney } from "@marunthagam/ui";
import { finalAccountsPeriod } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useFinalAccounts } from "../queries";

/**
 * Financial reports (/reports/financial, ACX-07, RPT-07): the trading account, the profit and loss account and the balance sheet for a period, built from the ledgers and their groups (stock from the
 * stock movements at landed cost), the group register, and links to the trial balance, the ledger report and the outstanding report. Read-only; needs accounting.books.view. The balance sheet is as on the
 * last day and carries the profit of all the books so far; it says when it does not balance. Not a statutory (Schedule III) format.
 */
export function FinalAccountsScreen() {
  const permissions = usePermissions();
  const allowed = permissions.has("accounting.books.view");
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const check = finalAccountsPeriod.safeParse({ from, to });
  const rangeError = check.success ? undefined : check.error.issues[0]?.message;
  const q = useFinalAccounts(rangeError ? "" : from, rangeError ? "" : to, allowed);
  const d = q.data;
  const header = { eyebrow: "Reports", title: "Financial reports", description: "Trading, profit and loss and balance sheet from your books." };
  if (!permissions.isPending && !allowed) {
    return <ReportPage {...header}><Callout tone="warning">You don&rsquo;t have permission to see the books. Ask the business owner if you need it.</Callout></ReportPage>;
  }
  return (
    <ReportPage
      {...header}
      filters={
        <div className="flex flex-wrap items-end gap-3" data-testid="final-filters">
          <Field label="From" error={rangeError} optional><DatePicker value={from || d?.from || ""} onChange={setFrom} max={to || undefined} placeholder="Start of the year" /></Field>
          <Field label="To" optional><DatePicker value={to || d?.to || ""} onChange={setTo} min={from || undefined} placeholder="Today" /></Field>
        </div>
      }
    >
      {q.isError ? <Callout tone="critical">{problemMessage(q.error, "Couldn’t build the statements.")}</Callout> : !d ? <Skeleton className="h-64 w-full" /> : (
        <Tabs defaultValue="trading">
          <TabsList>
            <TabsTrigger value="trading">Trading and profit and loss</TabsTrigger>
            <TabsTrigger value="balance">Balance sheet</TabsTrigger>
            <TabsTrigger value="groups">Group register</TabsTrigger>
            <TabsTrigger value="more">Other reports</TabsTrigger>
          </TabsList>
          <TabsContent value="trading"><Trading d={d} /></TabsContent>
          <TabsContent value="balance"><BalanceSheet d={d} /></TabsContent>
          <TabsContent value="groups"><Groups d={d} /></TabsContent>
          <TabsContent value="more"><More /></TabsContent>
        </Tabs>
      )}
      {d && <ul className="mt-3 list-disc pl-5 text-[12.5px] text-ink-3" data-testid="final-notes">{(d.notes ?? []).map((n) => <li key={n}>{n}</li>)}</ul>}
    </ReportPage>
  );
}

function Lines({ lines }: { lines: FinalAccountsLine[] }) {
  return (
    <ul className="flex flex-col divide-y divide-line">
      {lines.map((l) => (
        <li key={l.label} className="flex flex-col gap-1 py-2">
          <div className="flex items-baseline justify-between gap-3"><span className="text-[13.5px] font-medium text-ink">{l.label}</span><span className="tabular-nums text-[13.5px] text-ink">{formatMoney(l.amount)}</span></div>
          {(l.ledgers ?? []).map((g) => <div key={g.id} className="flex items-baseline justify-between gap-3 pl-3 text-[12.5px] text-ink-3"><span>{g.name}</span><span className="tabular-nums">{formatMoney(g.amount)}</span></div>)}
        </li>
      ))}
    </ul>
  );
}

function TwoSides({ left, right, leftTitle, rightTitle, leftExtra, testId }: { left: FinalAccountsSide | undefined; right: FinalAccountsSide | undefined; leftTitle: string; rightTitle: string; leftExtra?: React.ReactNode; testId: string }) {
  return (
    <div className="grid gap-3 md:grid-cols-2" data-testid={testId}>
      <Card className="flex flex-col gap-2 p-4"><h3 className="text-[13px] font-medium text-ink-2">{leftTitle}</h3><Lines lines={left?.lines ?? []} /><div className="flex justify-between border-t border-line pt-2 text-[13.5px] font-medium"><span>Total</span><span className="tabular-nums">{formatMoney(left?.total)}</span></div>{leftExtra}</Card>
      <Card className="flex flex-col gap-2 p-4"><h3 className="text-[13px] font-medium text-ink-2">{rightTitle}</h3><Lines lines={right?.lines ?? []} /><div className="flex justify-between border-t border-line pt-2 text-[13.5px] font-medium"><span>Total</span><span className="tabular-nums">{formatMoney(right?.total)}</span></div></Card>
    </div>
  );
}

export function Trading({ d }: { d: FinalAccounts }) {
  return (
    <div className="flex flex-col gap-4">
      <p className="text-[12.5px] text-ink-3">{formatDate(d.from ?? "")} to {formatDate(d.to ?? "")}</p>
      <TwoSides testId="final-trading" leftTitle="Trading account: debit" rightTitle="Trading account: credit" left={d.tradingDebit} right={d.tradingCredit} />
      <TwoSides testId="final-pl" leftTitle="Profit and loss account: debit" rightTitle="Profit and loss account: credit" left={d.plDebit} right={d.plCredit} />
      <Card className="flex flex-wrap items-center justify-between gap-3 p-4">
        <span className="text-[13.5px] text-ink-2">Gross {Number(d.grossProfit) < 0 ? "loss" : "profit"} <span className="tabular-nums font-medium text-ink" data-testid="final-gross">{formatMoney(d.grossProfit)}</span></span>
        <span className="text-[13.5px] text-ink-2">Net {Number(d.netProfit) < 0 ? "loss" : "profit"} <span className="tabular-nums font-medium text-ink" data-testid="final-net">{formatMoney(d.netProfit)}</span></span>
      </Card>
    </div>
  );
}

export function BalanceSheet({ d }: { d: FinalAccounts }) {
  return (
    <div className="flex flex-col gap-3">
      <div className="flex items-center gap-2"><span className="text-[12.5px] text-ink-3">As on {formatDate(d.to ?? "")}</span><Badge tint={d.balanced ? "green" : "red"}><span data-testid="final-balanced">{d.balanced ? "Balanced" : "Does not balance"}</span></Badge></div>
      <TwoSides testId="final-balance" leftTitle="Liabilities and capital" rightTitle="Assets" left={d.liabilities} right={d.assets} />
    </div>
  );
}

function Groups({ d }: { d: FinalAccounts }) {
  return (
    <Card className="p-0" data-testid="final-groups">
      <table className="w-full text-[13px]">
        <thead><tr className="border-b border-line text-left text-ink-3"><th className="px-4 py-2 font-medium">Group</th><th className="px-4 py-2 font-medium">Nature</th><th className="px-4 py-2 text-right font-medium">Debit</th><th className="px-4 py-2 text-right font-medium">Credit</th></tr></thead>
        <tbody>{(d.groups ?? []).map((g) => <tr key={g.name} className="border-b border-line last:border-0"><td className="px-4 py-2 text-ink">{g.name} <span className="text-ink-3">({g.ledgers})</span></td><td className="px-4 py-2 text-ink-2">{g.nature}</td><td className="px-4 py-2 text-right tabular-nums">{g.debit ? formatMoney(g.debit) : ""}</td><td className="px-4 py-2 text-right tabular-nums">{g.credit ? formatMoney(g.credit) : ""}</td></tr>)}</tbody>
      </table>
    </Card>
  );
}

function More() {
  const links = [{ href: "/finance/trial-balance/", label: "Trial balance" }, { href: "/finance/ledger/", label: "Ledger report" }, { href: "/finance/account-groups/", label: "Ledger groups" }, { href: "/reports/outstanding/", label: "Outstanding and ageing" }, { href: "/finance/day-book/", label: "Day book" }];
  return <ul className="flex flex-col gap-2" data-testid="final-more">{links.map((l) => <li key={l.href}><Link href={l.href} className="text-[13.5px] text-ink underline underline-offset-4">{l.label}</Link></li>)}</ul>;
}
