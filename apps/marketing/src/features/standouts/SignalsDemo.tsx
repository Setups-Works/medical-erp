"use client";

import { useState } from "react";
import { Row, Tag } from "@/components/ui/Panel";
import { Segmented } from "@/components/ui/Segmented";
import { cn } from "@/lib/cn";

const people = ["Counter 1, morning", "Counter 1, evening", "Counter 2, morning", "Counter 2, evening"];
const rules = [
  { value: "cancel", label: "Cancelled bills", start: 5, counts: [2, 7, 1, 3] },
  { value: "reprint", label: "Reprinted bills", start: 5, counts: [4, 3, 6, 1] },
  { value: "return", label: "Returns without a bill", start: 3, counts: [0, 1, 1, 4] },
] as const;
const MAX = 8;

/** Move the threshold and see who would be flagged for the week. */
export function SignalsDemo() {
  const [rule, setRule] = useState<(typeof rules)[number]["value"]>("cancel");
  const r = rules.find((x) => x.value === rule)!;
  const [limit, setLimit] = useState<number>(r.start);
  const flagged = people.filter((_, i) => r.counts[i]! >= limit);
  return (
    <div className="rounded-panel bg-soft p-4 sm:p-7">
      <Segmented label="Rule" options={rules} value={rule} onChange={(v) => { setRule(v); setLimit(rules.find((x) => x.value === v)!.start); }} />
      <div className="mt-6 grid gap-6 md:grid-cols-2 md:gap-10">
        <ul className="grid gap-4">
          {people.map((p, i) => {
            const n = r.counts[i]!;
            return (
              <li key={p}>
                <p className="flex justify-between px-1 text-[15px]"><span className="font-medium">{p}</span><span className="num">{n}</span></p>
                <div className="relative mt-1.5 h-5 rounded-full bg-soft-2">
                  <div className={cn("h-full rounded-full transition-[width,background-color] duration-500 ease-out-expo", n >= limit ? "bg-amber-pack" : "bg-green")} style={{ width: `${(n / MAX) * 100}%` }} />
                  <span aria-hidden className="absolute -inset-y-1 w-0.5 bg-ink transition-[left] duration-300" style={{ left: `${(limit / MAX) * 100}%` }} />
                </div>
              </li>
            );
          })}
        </ul>
        <div>
          <label className="block rounded-card bg-paper p-5">
            <span className="flex items-baseline justify-between gap-3"><span className="font-medium">Tell me at</span><span className="num text-ink-2">{limit} in 7 days</span></span>
            <input type="range" className="slider mt-2" min={1} max={MAX} value={limit} onChange={(e) => setLimit(Number(e.target.value))} />
          </label>
          <div aria-live="polite">
            {flagged.length ? flagged.map((p) => <Row key={p} a={p} note="Open the bills, then write what you found" b={<Tag tone="amber">To look into</Tag>} />) : <Row a="Nothing unusual this week" />}
          </div>
        </div>
      </div>
    </div>
  );
}
