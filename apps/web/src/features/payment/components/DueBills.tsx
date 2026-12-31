"use client";

import { Button, Callout, Skeleton, cn, formatMoney } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { dueSummary, dueText, isOverdue, type MoneySpec } from "../money";

type Props = { spec: MoneySpec; bills: ReturnType<MoneySpec["useBills"]>; branchId: string; today: string };

/** What the chosen supplier or customer still has open, shown in the first dialog: overdue, due later, then each bill. */
export function DueBills({ spec, bills, branchId, today }: Props) {
  const { rows } = bills;
  const say = (text: string) => <p className="text-[12.5px] text-ink-3" data-testid={`${spec.id}-due-note`}>{text}</p>;
  if (!bills.allowed) return say(`You can’t see their open ${spec.bill}s, so this ${spec.noun} will be kept on account.`);
  if (!branchId) return say(`Choose the branch to see their open ${spec.bill}s.`);
  if (bills.isError) {
    return (
      <Callout tone="critical" action={<Button type="button" variant="outline" size="sm" onClick={() => void bills.refetch()}>Try again</Button>}>
        {problemMessage(bills.error, `Couldn't load the open ${spec.bill}s.`)}
      </Callout>
    );
  }
  if (!rows) return <Skeleton className="h-16" />;
  if (rows.length === 0) return say(`Nothing is due in this branch. The ${spec.noun} will be kept on account.`);

  const due = dueSummary(rows, today);
  const count = (n: number) => `${n} ${n === 1 ? spec.bill : `${spec.bill}s`}`;
  return (
    <section aria-label={`Open ${spec.bill}s`} className="rounded-ctl border border-line px-3 py-2" data-testid={`${spec.id}-due`}>
      <div className="flex flex-wrap gap-x-4 gap-y-1 text-[13px]">
        <span className={due.overdueCount > 0 ? "text-critical" : "text-ink-3"}>Overdue {count(due.overdueCount)} · <strong className="font-mono font-medium tabular-nums">{formatMoney(due.overdue)}</strong></span>
        <span className="text-ink-3">Due later {count(due.laterCount)} · <strong className="font-mono font-medium tabular-nums text-ink">{formatMoney(due.later)}</strong></span>
      </div>
      <ul className="mt-1 max-h-32 divide-y divide-line overflow-y-auto text-[12.5px]" tabIndex={0} aria-label={`Open ${spec.bill} list`}>
        {rows.map((b) => (
          <li key={b.id} className="grid grid-cols-[minmax(0,1fr)_auto_7rem] items-baseline gap-3 py-1">
            <span className="truncate font-mono text-ink">{b.docNo}</span>
            <span className={cn("whitespace-nowrap", isOverdue(b, today) ? "text-critical" : "text-ink-3")}>{dueText(b.dueDate, today)}</span>
            <span className="text-right font-mono tabular-nums text-ink">{formatMoney(b.open)}</span>
          </li>
        ))}
      </ul>
      {bills.limit && <p className="pt-1 text-[12px] text-ink-3">The {bills.limit} oldest are shown and counted.</p>}
    </section>
  );
}
