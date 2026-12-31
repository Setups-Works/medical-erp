"use client";

import { useState } from "react";
import { Amount } from "@/components/motion/Amount";
import { Segmented } from "@/components/ui/Segmented";
import { cn } from "@/lib/cn";
import { rupees } from "@/lib/money";

/* Sample sales in rupees. The three figures above the bars are worked out from these. */
const PERIODS = {
  today: { label: "Today", bars: [["9", 9200], ["10", 14800], ["11", 21600], ["12", 18400], ["1", 11200], ["2", 7600], ["3", 8900], ["4", 12300], ["5", 17800], ["6", 24600], ["7", 23150], ["8", 14700]], best: "Busiest hour", unit: "o’clock", avg: 590 },
  week: { label: "This week", bars: [["Mon", 171000], ["Tue", 158000], ["Wed", 164000], ["Thu", 184000], ["Fri", 192000], ["Sat", 214000], ["Sun", 98000]], best: "Best day", unit: "", avg: 604 },
  month: { label: "This month", bars: [["Week 1", 1140000], ["Week 2", 1212000], ["Week 3", 1181000], ["Week 4", 1296000]], best: "Best week", unit: "", avg: 611 },
} as const;
type Period = keyof typeof PERIODS;
const OPTIONS = (Object.keys(PERIODS) as Period[]).map((value) => ({ value, label: PERIODS[value].label }));

export function DashboardDemo() {
  const [period, setPeriod] = useState<Period>("today");
  const [point, setPoint] = useState<number | null>(null);
  const p = PERIODS[period];
  const max = Math.max(...p.bars.map((b) => b[1]));
  const total = p.bars.reduce((n, b) => n + b[1], 0);
  const top = p.bars.find((b) => b[1] === max)!;
  const shown = point === null ? null : p.bars[point];
  return (
    <div className="rounded-panel bg-soft p-4 sm:p-7">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <Segmented label="Period" options={OPTIONS} value={period} onChange={(v) => { setPeriod(v); setPoint(null); }} />
        <span className="text-[15px] text-ink-3">All branches</span>
      </div>
      <dl className="mt-6 grid gap-2 sm:grid-cols-3">
        <div className="rounded-row bg-paper px-5 py-4"><dt className="text-[15px] text-ink-3">Sales</dt><dd className="text-[28px] font-semibold tracking-[-0.03em]"><Amount paise={total * 100} decimals={false} /></dd></div>
        <div className="rounded-row bg-paper px-5 py-4"><dt className="text-[15px] text-ink-3">Bills</dt><dd className="num text-[28px] font-semibold tracking-[-0.03em]">{Math.round(total / p.avg)}</dd></div>
        <div className="rounded-row bg-paper px-5 py-4"><dt className="text-[15px] text-ink-3">{p.best}</dt><dd className="num text-[28px] font-semibold tracking-[-0.03em]">{top[0]} {p.unit}</dd></div>
      </dl>
      <div className="mt-3 rounded-card bg-paper p-5">
        <p aria-live="polite" className="h-6 text-[15px] font-medium">{shown ? `${shown[0]} ${p.unit}: ${rupees(shown[1] * 100, false)}` : "Sales over time"}</p>
        <div className="mt-4 flex h-[210px] items-end gap-1.5 border-b border-line sm:gap-3" onMouseLeave={() => setPoint(null)}>
          {p.bars.map(([label, v], i) => (
            <button key={`${period}-${label}`} type="button" aria-label={`${label} ${p.unit}: ${rupees(v * 100, false)}`} onMouseEnter={() => setPoint(i)} onFocus={() => setPoint(i)} onClick={() => setPoint(i)}
              className="flex h-full flex-1 items-end justify-center">
              <span className={cn("block w-full max-w-24 origin-bottom rounded-t-[6px] transition-colors", point === i ? "bg-ink" : "bg-green")}
                style={{ height: `${(v / max) * 100}%`, animation: `grow 0.7s var(--ease-out-expo) ${i * 35}ms backwards` }} />
            </button>
          ))}
        </div>
        <div aria-hidden className="mt-2 flex gap-1.5 text-center text-[13px] text-ink-3 sm:gap-3">{p.bars.map(([l]) => <span key={l} className="flex-1">{l}</span>)}</div>
      </div>
    </div>
  );
}
