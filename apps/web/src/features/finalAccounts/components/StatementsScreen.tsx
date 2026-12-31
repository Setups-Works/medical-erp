"use client";

import Link from "next/link";
import { Callout, Card, PageHeader, formatMoney } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useFinalAccounts } from "../queries";

const LINKS = [
  { href: "/finance/trial-balance/", label: "Trial balance", text: "Every ledger as debit or credit on a day." },
  { href: "/finance/profit-and-loss/", label: "Profit & loss", text: "Trading and profit and loss for a period." },
  { href: "/finance/balance-sheet/", label: "Balance sheet", text: "What the business owns and owes." },
  { href: "/finance/cash-flow/", label: "Cash flow", text: "Cash and bank movement by activity." },
  { href: "/finance/account-groups/", label: "Ledger groups", text: "The group register behind the statements." },
  { href: "/finance/ledger/", label: "Ledger report", text: "One ledger, entry by entry." },
];

/** /finance/statements (ACC-08, ACX-07): the way into the final accounts. */
export function StatementsScreen() {
  const permissions = usePermissions();
  const allowed = permissions.has("accounting.books.view");
  const q = useFinalAccounts("", "", allowed);
  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="Finance" title="Financial statements" description="The final accounts, built from your books." />
      {!permissions.isPending && !allowed && <Callout tone="warning">You don&rsquo;t have permission to see the books.</Callout>}
      {q.isError && <Callout tone="critical">{problemMessage(q.error, "Couldn’t load this year’s figures.")}</Callout>}
      {q.data && (
        <p className="text-[13px] text-ink" data-testid="statements-summary">
          This year: net result {formatMoney(q.data.netProfit ?? "0")} · balance sheet {q.data.balanced ? "balances" : "does not balance"}
        </p>
      )}
      <div className="grid gap-3 sm:grid-cols-2">
        {LINKS.map((l) => (
          <Card key={l.href} className="flex flex-col gap-1 p-4">
            <Link href={l.href} className="text-[14px] font-medium text-ink underline underline-offset-4">
              {l.label}
            </Link>
            <p className="text-[12.5px] text-ink-3">{l.text}</p>
          </Card>
        ))}
      </div>
    </div>
  );
}
