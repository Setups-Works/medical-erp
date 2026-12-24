"use client";

import { AnimatePresence, motion } from "motion/react";
import { useState } from "react";
import { Amount } from "@/components/motion/Amount";
import { Button } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { Tag } from "@/components/ui/Panel";
import { cn } from "@/lib/cn";
import { rupees } from "@/lib/money";
import { distributors, medicines, ranked, stockText } from "./offers";

const ease = [0.16, 1, 0.3, 1] as const;
const STEP = 5;
const MAX = 60;

/** Three medicines, four distributors. Offers reorder with the quantity, and the basket splits into one order each. */
export function CompareDemo() {
  const [at, setAt] = useState(0);
  const [qty, setQty] = useState(() => medicines.map((m) => m.start));
  /** A distributor picked by hand; null follows the best offer. */
  const [picked, setPicked] = useState<(string | null)[]>(() => medicines.map(() => null));
  const [placed, setPlaced] = useState(false);

  const rows = medicines.map((m, i) => {
    const offers = ranked(m.offers, qty[i]!);
    return { ...m, qty: qty[i]!, offers, chosen: offers.find((o) => o.from === picked[i]) ?? offers[0]! };
  });
  const now = rows[at]!;
  const usable = now.offers.filter((o) => !o.short);
  const spread = usable.length > 1 ? usable.at(-1)!.each - usable[0]!.each : 0;

  const orders = Object.keys(distributors).flatMap((name) => {
    const lines = rows.filter((r) => r.chosen.from === name);
    return lines.length ? [{ name, items: lines.map((l) => `${l.qty} ${l.name}`).join(", "), total: lines.reduce((sum, l) => sum + l.chosen.amount, 0) }] : [];
  });
  const change = (fn: () => void) => { setPlaced(false); fn(); };
  const setAll = (i: number, next: number) => change(() => { setAt(i); setQty((q) => q.map((v, j) => (j === i ? Math.min(MAX, Math.max(STEP, next)) : v))); });

  return (
    <div className="compare grid gap-4 lg:grid-cols-2">
      <div className="flex flex-col rounded-panel bg-soft p-4 sm:p-7">
          <h3 className="px-1 text-[17px] font-medium">What you need</h3>
          <ul className="mt-3 grid gap-2">
            {rows.map((r, i) => (
              <li key={r.name} className={cn("flex items-center gap-2 rounded-row p-2 pl-4 transition-colors", i === at ? "bg-green text-paper" : "bg-paper")}>
                <button type="button" aria-pressed={i === at} onClick={() => setAt(i)} className="min-w-0 grow py-1.5 text-left">
                  <span className="block font-medium">{r.name}</span>
                  <span className={cn("block text-[13.5px]", i === at ? "text-mint" : "text-ink-3")}>{r.chosen.from}</span>
                </button>
                <span className={cn("flex shrink-0 items-center rounded-full", i === at ? "bg-green-deep" : "bg-soft")}>
                  <button type="button" aria-label={`Fewer ${r.name}`} disabled={r.qty <= STEP} onClick={() => setAll(i, r.qty - STEP)} className="grid size-11 place-items-center rounded-full disabled:opacity-35"><Icon name="minus" className="size-4" /></button>
                  <span className="num w-7 text-center font-medium" aria-label={`${r.qty} strips`}>{r.qty}</span>
                  <button type="button" aria-label={`More ${r.name}`} disabled={r.qty >= MAX} onClick={() => setAll(i, r.qty + STEP)} className="grid size-11 place-items-center rounded-full disabled:opacity-35"><Icon name="plus" className="size-4" /></button>
                </span>
              </li>
            ))}
          </ul>
        <div className="mt-6 flex grow flex-col justify-between gap-5">
          <div>
            <h3 className="px-1 text-[17px] font-medium" aria-live="polite">{placed ? "Done. Each distributor has its own order." : `One basket, ${orders.length} ${orders.length === 1 ? "order" : "orders"}`}</h3>
            <ul className="mt-2 min-h-[210px]">
              <AnimatePresence mode="popLayout" initial={false}>
                {orders.map((o) => (
                  <motion.li key={o.name} layout="position" initial={{ opacity: 0, y: 16 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0 }} transition={{ duration: 0.4, ease }} className="flex min-h-[70px] items-center justify-between gap-4 border-b border-line px-1 py-2.5">
                    <span className="min-w-0"><span className="block font-medium">{o.name}</span><span className="block text-[14px] text-ink-3">{o.items}</span></span>
                    <span className="flex shrink-0 flex-wrap items-center justify-end gap-x-3 gap-y-1">{placed && <Tag tone={distributors[o.name]!.live ? "green" : "amber"}>{distributors[o.name]!.live ? "Sent" : "Ready to send"}</Tag>}<span className="font-medium"><Amount paise={o.total} /></span></span>
                  </motion.li>
                ))}
              </AnimatePresence>
            </ul>
          </div>
          {placed ? <Button variant="outline" className="w-full bg-paper" onClick={() => setPlaced(false)}>Change the basket</Button> : <Button className="w-full" onClick={() => setPlaced(true)}>Place the orders</Button>}
        </div>
      </div>

      <div className="flex flex-col rounded-panel bg-green-wash p-4 sm:p-7">
          <div className="flex items-baseline justify-between gap-4 px-1"><h3 className="text-[17px] font-medium">Who has {now.name}</h3><span className="text-right text-[14px] text-ink-3">Real cost a strip</span></div>
          <ul className="mt-3 grid grow auto-rows-fr gap-2">
            {now.offers.map((o, i) => {
              const on = o.from === now.chosen.from;
              const src = distributors[o.from]!;
              return (
                <motion.li key={o.from} layout transition={{ duration: 0.5, ease }}>
                  <button type="button" aria-pressed={on} disabled={o.short} onClick={() => change(() => setPicked((p) => p.map((v, j) => (j === at ? (i === 0 ? null : o.from) : v))))}
                    className={cn("flex h-full w-full items-center justify-between gap-4 rounded-row bg-paper px-4 py-3 text-left transition-shadow", on ? "shadow-[inset_0_0_0_2px_var(--color-green)]" : "enabled:hover:shadow-[inset_0_0_0_2px_var(--color-line)]")}>
                    <span className="min-w-0">
                      <span className="flex flex-wrap items-center gap-x-2.5 gap-y-1"><span className="font-medium">{o.from}</span><Tag tone={src.live ? "green" : "plain"}>{src.label}</Tag>{i === 0 && !o.short && <Tag tone="amber">Best</Tag>}</span>
                      <span className="mt-0.5 block text-[14px] text-ink-3">{rupees(o.rate)}{o.discount ? `, ${o.discount}% off` : ""}{o.scheme ? `, ${o.scheme[0]}+${o.scheme[1]}` : ""}</span>
                      <span className={cn("block text-[14px]", o.short ? "text-red" : "text-ink-3")}>{stockText(o)}{o.free ? `, ${o.free} free` : ""}</span>
                    </span>
                    <span className="num shrink-0 text-[24px] font-semibold tracking-[-0.025em]">{o.short ? <span className="text-[15px] font-medium text-red">Short</span> : <Amount paise={o.each} />}</span>
                  </button>
                </motion.li>
              );
            })}
          </ul>
          <p className="mt-5 px-1 text-[15px] text-ink-2" aria-live="polite">
            {now.chosen.short ? `${now.chosen.from} doesn’t have enough ${now.name}.` : spread > 0 && now.chosen.from === usable[0]!.from ? `For ${now.qty} strips of ${now.name}, the best price is ${rupees(spread)} a strip under the dearest.` : `${now.name} comes from ${now.chosen.from}.`}
          </p>
          <p className="mt-1 px-1 text-[14px] text-ink-3">Sample names and prices, before GST. Tap an offer to choose it yourself.</p>
      </div>
    </div>
  );
}
