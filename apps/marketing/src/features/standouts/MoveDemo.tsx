"use client";

import { motion } from "motion/react";
import { useState } from "react";
import { Button } from "@/components/ui/Button";
import { Row } from "@/components/ui/Panel";
import { cn } from "@/lib/cn";

/* Same reasoning as inventory/service/ReallocationService: leave stock its own branch will sell in time; otherwise offer it to
 * the branch with the largest need (30 days of its sales, less what it holds). Sales are strips per 10 days, to stay whole. */
const HERE = { name: "Main Road", held: 40, per10: 5 };
const STATION = { name: "Station Road", held: 7, per10: 6 };
const TEMPLE = { name: "Temple Street", per10: 15 };
const COVER = 30;
const SCALE = 60;
const need = (per10: number, held: number) => (per10 * COVER) / 10 - held;

export function MoveDemo() {
  const [days, setDays] = useState(45);
  const [held, setHeld] = useState(10);
  const [moved, setMoved] = useState(false);
  const sells = Math.floor((HERE.per10 * days) / 10);
  const fine = sells >= HERE.held;
  const toTemple = need(TEMPLE.per10, held) >= need(STATION.per10, STATION.held);
  const to = toTemple ? TEMPLE.name : STATION.name;
  const qty = fine ? 0 : Math.min(HERE.held, toTemple ? need(TEMPLE.per10, held) : need(STATION.per10, STATION.held));
  const sent = moved ? qty : 0;
  const bars = [
    { name: HERE.name, n: HERE.held - sent },
    { name: TEMPLE.name, n: held + (toTemple ? sent : 0) },
    { name: STATION.name, n: STATION.held + (toTemple ? 0 : sent) },
  ];
  const slider = (label: string, value: number, unit: string, min: number, max: number, set: (n: number) => void) => (
    <label className="block rounded-card bg-paper p-5">
      <span className="flex items-baseline justify-between gap-3"><span className="font-medium">{label}</span><span className="num shrink-0 text-ink-2">{value} {unit}</span></span>
      <input type="range" className="slider mt-2" min={min} max={max} step={5} value={value} onChange={(e) => { setMoved(false); set(Number(e.target.value)); }} />
    </label>
  );
  return (
    <div className="grid gap-6 rounded-panel bg-soft p-4 sm:p-7 md:grid-cols-2 md:gap-10">
      <div className="grid content-start gap-3">
        {slider("Main Road’s 40 strips expire in", days, "days", 10, 90, setDays)}
        {slider("Temple Street already holds", held, "strips", 0, 45, setHeld)}
      </div>
      <div className="flex flex-col justify-between gap-6">
        <ul className="grid gap-4">
          {bars.map((b) => (
            <li key={b.name}>
              <p className="flex justify-between px-1 text-[15px]"><span className="font-medium">{b.name}</span><span className="num">{b.n} strips</span></p>
              <div className="mt-1.5 h-5 overflow-hidden rounded-full bg-soft-2"><motion.div className={cn("h-full rounded-full", b.name === HERE.name && !fine && !moved ? "bg-amber-pack" : "bg-green")} initial={false} animate={{ width: `${(b.n / SCALE) * 100}%` }} transition={{ duration: 0.8, ease: [0.16, 1, 0.3, 1] }} /></div>
            </li>
          ))}
        </ul>
        <div>
          <div aria-live="polite">
            {fine ? <Row a="Leave it where it is" note={`Main Road sells about ${sells} strips by then`} />
              : <Row a={moved ? `${qty} strips on their way to ${to}` : `Move ${qty} strips to ${to}`} note={`Main Road will sell only about ${sells} of its 40 in time`} />}
          </div>
          <Button className="mt-3 w-full" disabled={fine || moved} onClick={() => setMoved(true)}>{moved ? "Transfer created" : "Create the transfer"}</Button>
        </div>
      </div>
    </div>
  );
}
