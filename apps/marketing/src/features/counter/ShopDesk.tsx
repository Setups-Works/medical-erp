"use client";

import { AnimatePresence, MotionConfig, motion, useInView, useReducedMotion } from "motion/react";
import { useEffect, useRef, useState } from "react";
import { Amount } from "@/components/motion/Amount";
import { Button } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { cn } from "@/lib/cn";
import { rupees } from "@/lib/money";
import { type Pay, earlier, low, next, opening, otherRefills, refills, shortDated, usual } from "./shopDay";

const ease = [0.16, 1, 0.3, 1] as const;
const card = "rounded-[20px] bg-paper p-5";
const shade: Record<Pay, string> = { UPI: "bg-green", Cash: "bg-mint-2", Card: "bg-mint" };
const staff = { 1: "Anbu", 2: "Selvi" } as const;

/** The shop's own screen. Save a bill and each part it touches moves: takings, drawer, shelf, refills. Drawn at 1208 by 696 and scaled (.fit-window). */
export function ShopDesk() {
  const [n, setN] = useState(0);
  const touched = useRef(false);
  const root = useRef<HTMLDivElement>(null);
  const seen = useInView(root, { once: true, amount: 0.4 });
  const still = useReducedMotion();
  // The first bill saves itself, to show what the button does.
  useEffect(() => {
    if (!seen || still) return;
    const t = setTimeout(() => { if (!touched.current) setN(1); }, 1700);
    return () => clearTimeout(t);
  }, [seen, still]);

  const saved = next.slice(0, n);
  const last = saved.at(-1);
  const sum = (pay?: Pay) => saved.reduce((s, b) => s + (!pay || b.pay === pay ? b.paise : 0), 0);
  const taken = (name: string) => saved.reduce((s, b) => s + (b.takes?.[name] ?? 0), 0);
  const total = opening.paid.UPI + opening.paid.Cash + opening.paid.Card + sum();
  const paid = (["UPI", "Cash", "Card"] as const).map((p) => [p, opening.paid[p] + sum(p)] as const);
  const collected = new Set(saved.flatMap((b) => b.refill ?? []));
  const bills = [...[...saved].reverse(), ...earlier].slice(0, 4);
  const top = Math.max(...usual.map((u) => u[1]));
  const done = n === next.length;
  const tiles = [
    { t: "Takings today", v: <Amount paise={total} />, note: `${rupees(usual.slice(0, 3).reduce((s, u) => s + u[1], 0), false)} by noon last Thursday`, on: !!last },
    { t: "Bills", v: <span className="num">{opening.bills + n}</span>, note: "2 on hold", on: !!last },
    { t: "Cash in the drawer", v: <Amount paise={opening.float + paid[1]![1]} />, note: `Opened with ${rupees(opening.float, false)}`, on: last?.pay === "Cash" },
    { t: "Refills to hand over", v: <span className="num">{refills.length + otherRefills - collected.size}</span>, note: `${collected.size} collected since 11:20`, on: !!last?.refill },
  ];
  const says = !last ? "Save a bill and watch what moves." : `Bill ${last.no}, ${rupees(last.paise)} by ${last.pay}. ${last.refill ? `${last.refill}’s refill is ticked off.` : last.takes ? `${Object.keys(last.takes)[0]} comes off the shelf.` : ""}${last.pay === "Cash" ? " The drawer goes up." : ""}`;

  return (
    <MotionConfig reducedMotion="user">
      <div ref={root} className="rounded-panel bg-green p-3 text-paper sm:p-5">
        <div className="flex flex-col justify-between gap-4 px-2 pt-2 pb-4 sm:flex-row sm:items-center sm:px-3 sm:pb-5">
          <p aria-live="polite" className="text-[clamp(1.1rem,1.6vw,1.35rem)] leading-snug font-medium tracking-[-0.015em] max-sm:min-h-[3.9em]">{says}</p>
          <Button onClick={() => { touched.current = true; setN(done ? 0 : n + 1); }} className="shrink-0 bg-paper! text-green! hover:bg-mint!">{done ? "Start the morning again" : "Save the next bill"}</Button>
        </div>
        <div className="fit-window [--h:696]">
          <div role="group" aria-label="Sample shop screen" className="dash-window grid grid-rows-[auto_auto_minmax(0,1fr)_auto] gap-3 overflow-hidden rounded-[24px] bg-soft p-5 text-ink">
            <div className="flex items-center justify-between px-1">
              <p className="text-[24px] font-semibold tracking-[-0.03em]">Annai Medicals <span className="ml-2 text-[15px] font-normal tracking-normal text-ink-3">Thursday 24 December, 11:20</span></p>
              <ul className="flex gap-2 text-[15px]">{([1, 2] as const).map((c) => <li key={c} className={cn("flex items-center gap-2 rounded-full px-4 py-1.5 transition-colors duration-500", last?.counter === c ? "bg-green text-paper" : "bg-paper")}><i className={cn("size-2 rounded-full", last?.counter === c ? "bg-mint" : "bg-mint-2")} />Counter {c}, {staff[c]}</li>)}</ul>
            </div>
            <dl className="grid grid-cols-4 gap-3">
              {tiles.map((t) => (
                <motion.div key={`${t.t}${t.on ? n : ""}`} initial={t.on ? { scale: 1.035 } : false} animate={{ scale: 1 }} transition={{ type: "spring", duration: 0.7, bounce: 0.4 }} className={cn("rounded-[20px] px-5 py-4 transition-colors duration-500", t.on ? "bg-green-wash" : "bg-paper")}>
                  <dt className="text-[15px] text-ink-2">{t.t}</dt><dd><span className="block text-[32px] leading-tight font-semibold tracking-[-0.04em]">{t.v}</span><span className="block text-[13.5px] text-ink-3">{t.note}</span></dd>
                </motion.div>
              ))}
            </dl>
            <div className="grid min-h-0 grid-cols-[minmax(0,1.45fr)_minmax(0,1fr)] gap-3">
              <div className={cn(card, "flex flex-col")}>
                <p className="flex items-baseline justify-between text-[16px] font-medium">By the hour<span className="flex gap-4 text-[13.5px] font-normal text-ink-3"><span className="flex items-center gap-1.5"><i className="size-2.5 rounded-[3px] bg-green" />Today</span><span className="flex items-center gap-1.5"><i className="size-2.5 rounded-[3px] bg-soft-2" />Last Thursday</span></span></p>
                <div aria-hidden className="mt-3 flex grow gap-2.5">
                  {usual.map(([h, was], i) => {
                    const now = opening.hours[i];
                    const v = now ? now[1] + (i === opening.hours.length - 1 ? sum() : 0) : 0;
                    return (
                      <span key={h} className="flex flex-1 flex-col text-center text-[13px] text-ink-3">
                        <span className="relative grow"><span className="absolute inset-x-0 bottom-0 rounded-[9px] bg-soft-2" style={{ height: `${(was / top) * 100}%` }} />{now && <motion.span initial={{ height: 0 }} animate={{ height: `${(v / top) * 100}%` }} transition={{ duration: 0.8, ease, delay: n ? 0 : i * 0.08 }} className={cn("absolute inset-x-[18%] bottom-0 rounded-[7px]", i === 2 ? "bg-amber-pack" : "bg-green")} />}</span>
                        <span className="mt-1.5 num">{h}</span>
                      </span>
                    );
                  })}
                </div>
              </div>
              <div className={cn(card, "overflow-hidden pb-2")}>
                <p className="flex items-baseline justify-between text-[16px] font-medium">Just billed<span className="flex gap-3 text-[13.5px] font-normal text-ink-3">{paid.map(([p, v]) => <span key={p} className="num flex items-center gap-1.5"><i className={cn("size-2.5 rounded-[3px]", shade[p])} />{p} {Math.round((v / total) * 100)}%</span>)}</span></p>
                <ul className="mt-2">
                  <AnimatePresence initial={false} mode="popLayout">
                    {bills.map((b) => (
                      <motion.li key={b.no} layout initial={{ opacity: 0, y: -26 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0 }} transition={{ duration: 0.55, ease }} className="flex items-center justify-between gap-4 border-b border-line py-[7px] text-[15px] last:border-0">
                        <span className="min-w-0"><span className="block font-medium">{b.who}</span><span className="block truncate text-[13px] text-ink-3">{b.no}, {b.what}</span></span>
                        <span className="shrink-0 text-right"><span className="num block font-medium">{rupees(b.paise)}</span><span className="block text-[13px] text-ink-3">{b.pay}</span></span>
                      </motion.li>
                    ))}
                  </AnimatePresence>
                </ul>
              </div>
            </div>
            <div className="grid grid-cols-3 gap-3 text-[15px]">
              <div className={card}><p className="text-[16px] font-medium">Sell these first</p><ul className="mt-1">{shortDated.map((s) => <li key={s.name} className="flex justify-between gap-3 border-b border-line py-1.5 last:border-0 last:pb-0"><span>{s.name} <span className="text-[13px] text-ink-3">{s.batch}, {s.exp}</span></span><span className={cn("num font-medium transition-colors", taken(s.name) > 0 && "text-green")}>{s.qty - taken(s.name)} strips</span></li>)}</ul></div>
              <div className={card}><p className="text-[16px] font-medium">Refills due today</p><ul className="mt-1">{refills.map((r) => { const ok = collected.has(r.who); return <li key={r.who} className="flex justify-between gap-3 border-b border-line py-1.5 last:border-0 last:pb-0"><span className={cn("transition-colors", ok && "text-ink-3")}>{r.who} <span className="text-[13px] text-ink-3">{r.what}</span></span><span className={cn("flex items-center gap-1 font-medium", ok ? "text-green" : "text-amber")}>{ok && <Icon name="check" className="size-4" />}{ok ? "Collected" : "Waiting"}</span></li>; })}</ul></div>
              <div className={card}><p className="text-[16px] font-medium">Running low</p><ul className="mt-1">{low.map((l) => { const left = l.left - taken(l.name); return <li key={l.name} className="grid grid-cols-[104px_minmax(0,1fr)_auto] items-center gap-3 border-b border-line py-1.5 last:border-0 last:pb-0"><span>{l.name}</span><span aria-hidden className="h-1.5 rounded-full bg-soft-2"><span className={cn("block h-full rounded-full transition-[width] duration-700 ease-out-expo", left / l.at < 0.28 ? "bg-red" : "bg-amber-pack")} style={{ width: `${(left / l.at) * 100}%` }} /></span><span className="num font-medium">{left} left</span></li>; })}</ul></div>
            </div>
          </div>
        </div>
      </div>
    </MotionConfig>
  );
}
