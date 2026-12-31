"use client";

import { Card } from "@marunthagam/ui";

type Props = { rows?: { label: string; value: string; testId?: string }[]; label: string; value: string; note?: React.ReactNode; valueTestId?: string; noteTestId?: string };

/** The totals card beside a document being typed. Every figure is worked out by the screen; nothing is calculated here. */
export function DocumentTotals({ rows = [], label, value, note, valueTestId, noteTestId }: Props) {
  return (
    <Card>
      <h2 className="mb-2.5 text-[14px] font-medium text-ink">Totals</h2>
      <dl>
        {rows.map((r) => (
          <div key={r.label} className="flex justify-between gap-3 py-1 text-[13px] text-ink-3">
            <dt>{r.label}</dt>
            <dd className="font-mono tabular-nums text-ink" data-testid={r.testId}>{r.value}</dd>
          </div>
        ))}
      </dl>
      <div className="mt-2 flex items-baseline justify-between gap-3 border-t border-line pt-3">
        <span className="text-[13.5px] font-medium text-ink">{label}</span>
        <span className="font-display text-[24px] font-semibold tabular-nums text-ink" data-testid={valueTestId}>{value}</span>
      </div>
      {note && <p className="mt-1 text-[12px] text-ink-3" data-testid={noteTestId}>{note}</p>}
    </Card>
  );
}
