"use client";

import { animate, useInView, useReducedMotion } from "motion/react";
import { useEffect, useRef, useState } from "react";
import { Amount } from "@/components/motion/Amount";
import { Icon } from "@/components/ui/Icon";
import { cn } from "@/lib/cn";

const MONTHS = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];
/** Months before expiry when the warning starts. A setting in the app. */
const NEAR = 2;
/** `end` = months from the start of January until the batch expires; past 12 the bar runs off the year. Value in paise. */
const BATCHES = [
  { name: "Cefixime 200", batch: "CF2291", qty: "18 strips", end: 2, value: 198000 },
  { name: "Insulin vial", batch: "IN0418", qty: "4 vials", end: 4, value: 164000 },
  { name: "Amoxicillin 500", batch: "AM1120", qty: "24 strips", end: 6, value: 172800 },
  { name: "Cetirizine 10", batch: "CT118", qty: "42 strips", end: 8, value: 159600 },
  { name: "Pantoprazole 40", batch: "PT0817", qty: "26 strips", end: 10, value: 249600 },
  { name: "ORS sachet", batch: "OR077", qty: "60 sachets", end: 11, value: 132000 },
  { name: "Telmisartan 40", batch: "TL402", qty: "31 strips", end: 15, value: 223200 },
];
type State = "ok" | "near" | "gone";
const pct = (m: number) => `${(Math.min(12, Math.max(0, m)) / 12) * 100}%`;

/** A year of expiry dates. Drag the line across the months: a batch asks to be sold first, then is blocked. */
export function ExpiryShelf() {
  const [at, setAt] = useState(0);
  const [touched, setTouched] = useState(false);
  const root = useRef<HTMLDivElement>(null);
  const plot = useRef<HTMLDivElement>(null);
  const seen = useInView(root, { once: true, amount: 0.6 });
  const still = useReducedMotion();
  const rows = BATCHES.map((b) => { const left = b.end - at; return { ...b, left, state: (left <= 0 ? "gone" : left <= NEAR ? "near" : "ok") as State }; });
  const worth = (s: State) => rows.reduce((n, r) => (r.state === s ? n + r.value : n), 0);
  const month = MONTHS[Math.min(11, Math.floor(at))]!;

  // The line moves by itself once, to show that it can.
  useEffect(() => {
    if (!seen || still || touched) return;
    const run = animate(0, 4.6, { duration: 3.2, delay: 0.5, ease: [0.45, 0, 0.2, 1], onUpdate: setAt });
    return () => run.stop();
  }, [seen, still, touched]);

  const move = (e: React.PointerEvent) => {
    const box = plot.current!.getBoundingClientRect();
    setTouched(true);
    setAt(Math.min(12, Math.max(0, ((e.clientX - box.left) / box.width) * 12)));
  };

  return (
    <div ref={root} className="select-none rounded-panel bg-soft p-5 sm:p-8 lg:px-10">
      <div className="flex flex-wrap items-end justify-between gap-x-8 gap-y-4">
      <dl className="grid w-full grid-cols-3 gap-3 sm:flex sm:w-auto sm:gap-14">
        {([["Good to sell", "ok", "text-green"], ["Sell first", "near", "text-amber"], ["Blocked", "gone", "text-red"]] as const).map(([t, s, c]) => (
          <div key={s}><dt className="text-[14px] text-ink-3 sm:text-[15px]">{t}</dt><dd className={cn("text-[clamp(1.15rem,2.4vw,2.1rem)] leading-tight font-semibold tracking-[-0.035em] transition-colors", worth(s) ? c : "text-ink-3")}><Amount paise={worth(s)} decimals={false} /></dd></div>
        ))}
      </dl>
      <p className="flex items-center gap-2 text-[14px] text-ink-3"><span aria-hidden className="h-3 w-6 shrink-0 rounded-full bg-amber-pack" />Warning time: two months here, you set your own. Sample stock.</p>
      </div>

      <div className="relative mt-6 sm:mt-7">
        <ul className="grid gap-3 pt-14 sm:gap-1.5">
          {rows.map((r) => (
            <li key={r.batch} className="grid grid-cols-[minmax(0,1fr)_auto] items-center gap-x-4 gap-y-1.5 sm:h-11 [@media(min-width:1024px)_and_(max-height:780px)]:h-9 sm:grid-cols-[168px_minmax(0,1fr)_124px]">
              <span className="min-w-0"><span className="block truncate text-[16px] leading-tight font-medium">{r.name}</span><span className="block truncate text-[13px] leading-tight text-ink-3">{r.qty}, {r.batch}</span></span>
              <span className={cn("text-right text-[15px] font-medium transition-colors duration-300 sm:order-last", r.state === "ok" ? "text-ink-3" : r.state === "near" ? "text-amber" : "text-red")}>{r.state === "gone" ? "Blocked" : r.state === "near" ? "Sell first" : `${Math.floor(r.left)} months left`}</span>
              <span aria-hidden className="relative col-span-2 h-5 overflow-hidden rounded-full bg-paper sm:col-span-1 sm:h-8 [@media(min-width:1024px)_and_(max-height:780px)]:h-7">
                <span className={cn("absolute inset-y-0 left-0 overflow-hidden transition-colors duration-500", r.end <= 12 && "rounded-r-full", r.state === "gone" ? "bg-red-wash" : "bg-green")} style={{ width: pct(r.end) }}>
                  <span className={cn("absolute inset-y-0 right-0 transition-opacity duration-500", r.state === "gone" ? "opacity-0" : "bg-amber-pack")} style={{ width: r.end > 12 ? 0 : `${(NEAR / r.end) * 100}%` }} />
                  <span className={cn("absolute inset-y-0 left-0 transition-colors duration-500", r.state === "gone" ? "bg-transparent" : "bg-mint/80")} style={{ width: `${Math.min(1, at / Math.min(12, r.end)) * 100}%` }} />
                </span>
              </span>
            </li>
          ))}
        </ul>

        {/* The draggable layer sits exactly over the bars. */}
        <div ref={plot} onPointerDown={(e) => { e.currentTarget.setPointerCapture(e.pointerId); move(e); }} onPointerMove={(e) => e.currentTarget.hasPointerCapture(e.pointerId) && move(e)}
          className="group absolute inset-0 cursor-ew-resize touch-pan-y select-none sm:right-[140px] sm:left-[184px]">
          <div aria-hidden className="absolute inset-x-0 top-0 grid h-9 grid-cols-12 items-center text-center text-[14px] text-ink-3">{MONTHS.map((m, i) => <span key={m} className={cn(i % 2 === 1 && "max-lg:invisible")}>{m}</span>)}</div>
          <input type="range" min={0} max={12} step={0.5} value={Math.round(at * 2) / 2} onChange={(e) => { setTouched(true); setAt(Number(e.target.value)); }} aria-label="Move through the year"
            aria-valuetext={`${month}: ${rows.filter((r) => r.state === "near").length} to sell first, ${rows.filter((r) => r.state === "gone").length} blocked`} className="peer pointer-events-none absolute inset-x-0 top-0 h-9 opacity-0" />
          <span aria-hidden className="absolute top-9 -bottom-2 w-0.5 -translate-x-1/2 rounded-full bg-ink max-sm:opacity-25" style={{ left: pct(at) }} />
          <span aria-hidden className="absolute top-0 flex h-9 items-center gap-1 rounded-full bg-ink px-2 text-[14px] font-medium text-paper transition-transform duration-300 peer-focus-visible:outline-2 peer-focus-visible:outline-offset-3 peer-focus-visible:outline-green group-active:scale-105" style={{ left: pct(at), translate: `${-50 + (at < 1 ? (1 - at) * 40 : at > 11 ? (11 - at) * 40 : 0)}% 0` }}>
            <Icon name="chevron" className="size-3.5 rotate-90" /><span className="min-w-[2.1em] text-center">{month}</span><Icon name="chevron" className="size-3.5 -rotate-90" />
          </span>
        </div>
      </div>
    </div>
  );
}
