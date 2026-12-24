"use client";

import Link from "next/link";
import { Callout, Card, DataTable, Skeleton, formatDate, formatMoney, type TableColumn } from "@marunthagam/ui";
import type { BankDashboardAccount } from "@marunthagam/api-client";
import { problemMessage } from "@/lib/problem";
import { useBankDashboard } from "../booksQueries";
import { BankEntriesCard } from "./BankEntriesCard";
import { showBalance } from "./BooksGate";

/** The bank dashboard (ACX-08) above the bank book: each account in the books and as cleared by the bank, the cheques, and the entries not cleared yet. */
export function BankDashboard() {
  const q = useBankDashboard();
  const d = q.data;
  const columns: TableColumn<BankDashboardAccount>[] = [
    { key: "name", header: "Bank account", cell: (r) => r.name },
    { key: "book", header: "Balance in the books", numeric: true, cell: (r) => showBalance(r.bookBalance) },
    { key: "cleared", header: "Cleared by the bank", numeric: true, cell: (r) => showBalance(r.clearedBalance) },
    { key: "in", header: "Receipts not cleared", numeric: true, cell: (r) => formatMoney(r.unreconciledReceipts ?? "0") },
    { key: "out", header: "Payments not cleared", numeric: true, cell: (r) => formatMoney(r.unreconciledPayments ?? "0") },
    { key: "count", header: "Entries waiting", numeric: true, cell: (r) => (r.oldestUnreconciled ? `${r.unreconciledCount} since ${formatDate(r.oldestUnreconciled)}` : "0") },
  ];
  if (q.isError) return <Callout tone="critical">{problemMessage(q.error, "Couldn't load the bank balances.")}</Callout>;
  if (!d) return <Skeleton className="h-40" />;
  const c = d.cheques;
  return (
    <div className="flex flex-col gap-4 print:hidden" data-testid="bank-dashboard">
      <DataTable label="Bank accounts" rows={d.accounts ?? []} getKey={(r) => r.ledgerId ?? ""} columns={columns} emptyTitle="No bank account in the books yet." data-testid="bank-accounts" />
      <Card className="flex flex-col gap-1 text-[13.5px] text-ink-2" data-testid="bank-cheques">
        <h2 className="text-[14px] font-medium text-ink">Cheques</h2>
        <p>{`Issued, not cleared: ${c?.issued ?? 0} for ${formatMoney(c?.issuedAmount ?? "0")} · cleared ${c?.issuedCleared ?? 0} · cancelled ${c?.issuedCancelled ?? 0}`}</p>
        <p>{`Received, not cleared: ${c?.received ?? 0} for ${formatMoney(c?.receivedAmount ?? "0")}, of which ${c?.postDated ?? 0} post-dated for ${formatMoney(c?.postDatedAmount ?? "0")} · cleared ${c?.receivedCleared ?? 0}`}</p>
        <Link href="/finance/cheques/" className="self-start underline underline-offset-4">Open the cheque register</Link>
      </Card>
      <BankEntriesCard accounts={d.accounts ?? []} />
    </div>
  );
}
