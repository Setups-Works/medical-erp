"use client";

import { AnimatePresence, motion } from "motion/react";
import { useEffect, useRef, useState } from "react";
import { Amount } from "@/components/motion/Amount";
import { ButtonLink } from "@/components/ui/Button";
import { Segmented } from "@/components/ui/Segmented";
import { moduleBySlug } from "@/content/modules";
import { cn } from "@/lib/cn";
import { MOTION_OK, gsap, useGSAP } from "@/lib/gsap";
import { rupees } from "@/lib/money";
import { expiring, figures, low, menu, periods } from "./data";

const ease = [0.16, 1, 0.3, 1] as const;
const money = (r: number) => rupees(r * 100, false);
const shades = ["bg-green", "bg-mint-2", "bg-mint", "bg-soft-2"];
const card = "rounded-[18px] border border-line bg-paper";

/** Below this width the buttons are too small to press, so the window is only a picture. */
const TOUCHABLE = 620;

/**
 * The hero: the owner's dashboard, always drawn 1208 by 800 and scaled to the page (.fit-window in globals.css), so a phone shows the same
 * landscape screen as a computer. Periods change the figures, the side menu opens a look at each area.
 */
export function DashboardHero() {
  const [at, setAt] = useState(0);
  const [picture, setPicture] = useState(false);
  const root = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const el = root.current;
    if (!el) return;
    const ro = new ResizeObserver(() => setPicture(el.clientWidth < TOUCHABLE));
    ro.observe(el);
    return () => ro.disconnect();
  }, []);
  useGSAP(() => {
    gsap.matchMedia().add(MOTION_OK, () => {
      gsap.from(root.current, { y: 90, scale: 0.965, autoAlpha: 0, duration: 1.3, ease: "expo.out", delay: 0.25, clearProps: "all" });
    });
  }, { scope: root });
  const item = menu[at]!;
  const mod = item.slug ? moduleBySlug(item.slug) : undefined;
  return (
    <div ref={root} className="fit-window max-sm:-mx-2.5">
      <p className="sr-only">Sample dashboard: today’s sales, purchases, margin, payments, expiring medicines and low stock.</p>
      <div role="group" aria-label="Sample dashboard" inert={picture} className="dash-window grid grid-cols-[232px_minmax(0,1fr)] overflow-hidden rounded-[28px] border border-line bg-soft text-ink shadow-float">
        <div className="flex flex-col justify-between border-r border-line">
          <div className="p-4 pt-6">
            <p className="px-2 font-brand text-[25px] leading-none">Marunthagam</p>
            <p className="mt-5 mb-4 flex items-center gap-2.5 px-2 text-[14px] leading-tight"><span aria-hidden className="grid size-9 place-items-center rounded-[10px] border border-line bg-paper text-[12px] font-semibold">AM</span><span><span className="block font-medium">Annai Medicals</span><span className="text-[13px] text-ink-3">Anna Nagar</span></span></p>
            <div className="flex flex-col gap-1">
              {menu.map((m, i) => (
                <button key={m.label} type="button" aria-pressed={i === at} onClick={() => setAt(i)}
                  className={cn("flex min-h-10 shrink-0 items-center gap-2.5 rounded-[11px] px-2.5 text-[15px] transition-colors", i === at ? "bg-paper font-medium text-green shadow-[inset_0_0_0_1px_var(--color-line)]" : "text-ink-2 hover:text-ink")}>
                  <svg viewBox="0 0 24 24" aria-hidden className="size-[17px] shrink-0 fill-none stroke-current" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round"><path d={m.d} /></svg>{m.label}
                </button>
              ))}
            </div>
          </div>
          <p className="border-t border-line p-4 px-6 text-[14px] leading-tight"><span className="block font-medium">Priya R.</span><span className="text-[13px] text-ink-3">Business owner</span></p>
        </div>
        <div className="min-w-0 bg-paper/60 px-8 py-6">
          <AnimatePresence mode="wait" initial={false}>
            <motion.div key={item.label} initial={{ opacity: 0, y: 14 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0 }} transition={{ duration: 0.3, ease }}>
              {mod ? <Area slug={mod.slug} /> : <Home />}
            </motion.div>
          </AnimatePresence>
        </div>
      </div>
    </div>
  );
}

function Home() {
  const [period, setPeriod] = useState<string>("today");
  const [hot, setHot] = useState<number | null>(null);
  const p = periods.find((x) => x.value === period)!;
  const f = figures(p);
  const top = Math.max(...p.bars.map((b) => b[1]));
  const shown = p.bars[hot ?? p.bars.length - 1]!;
  const tiles = [
    { t: "Sales", v: f.sales, note: p.change[0], versus: true },
    { t: "Purchases", v: f.purchases, note: p.change[1], versus: true },
    { t: "Gross margin", text: p.margin, note: p.change[2], versus: true },
    { t: "Collected", v: f.collected, note: `${money(f.sales - f.collected)} on credit` },
    { t: "To receive", v: 469200, note: "₹62,400 overdue" },
    { t: "To pay", v: 312400, note: "₹84,200 this week" },
  ];
  return (
    <>
      <div className="flex flex-wrap items-end justify-between gap-x-6 gap-y-4">
        <div><p className="text-[14px] text-ink-3">Thursday, 24 December</p><h2 className="mt-1 text-[32px] leading-tight tracking-[-0.03em]">Good morning, Priya</h2></div>
        <Segmented label="Period" options={periods} value={period} onChange={(v) => { setPeriod(v); setHot(null); }} />
      </div>

      <dl className="mt-5 grid grid-cols-6 gap-px overflow-hidden rounded-[18px] border border-line bg-line">
        {tiles.map((t) => (
          <div key={t.t} className="bg-paper px-4 py-3.5">
            <dt className="text-[14px] text-ink-3">{t.t}</dt>
            <dd><span className="mt-0.5 block text-[25px] leading-tight font-semibold tracking-[-0.035em]">{t.v == null ? <span className="num">{t.text}</span> : <Amount paise={t.v * 100} decimals={false} />}</span>
              <span className="block text-[13px] leading-snug text-ink-3">{t.versus ? <><span className="block font-medium text-green">{t.note}</span>vs {p.versus}</> : t.note}</span></dd>
          </div>
        ))}
      </dl>

      <div className="mt-3.5 grid grid-cols-[minmax(0,1.8fr)_minmax(0,1fr)] gap-3.5">
        <div className={cn(card, "p-5")}>
          <div className="flex flex-wrap items-baseline justify-between gap-x-4 gap-y-1">
            <h3 className="text-[16px] font-medium">Sales and purchases</h3>
            <p className="num flex flex-wrap gap-x-4 text-[13.5px] text-ink-3"><span>{shown[0]}</span><span className="flex items-center gap-1.5"><i className="size-2.5 rounded-[3px] bg-green" />Sales {money(shown[1])}</span><span className="flex items-center gap-1.5"><i className="size-2.5 rounded-[3px] bg-mint" />Purchases {money(shown[2])}</span></p>
          </div>
          <div className="mt-4 flex h-[150px] gap-1 border-b border-line" onMouseLeave={() => setHot(null)}>
            {p.bars.map((b, i) => (
              <button key={`${period}-${b[0]}`} type="button" aria-label={`${b[0]}: sales ${money(b[1])}, purchases ${money(b[2])}`} onMouseEnter={() => setHot(i)} onFocus={() => setHot(i)} onClick={() => setHot(i)} className={cn("flex flex-1 items-end justify-center gap-1 rounded-t-[8px] transition-colors", hot === i && "bg-soft")}>
                {[b[1], b[2]].map((n, k) => <span key={k} className={cn("w-[26%] max-w-5 origin-bottom rounded-t-[4px]", k ? "bg-mint" : "bg-green")} style={{ height: `${Math.max(1, (n / top) * 96)}%`, animation: `grow 0.7s var(--ease-out-expo) ${i * 0.04}s backwards` }} />)}
              </button>
            ))}
          </div>
          <div aria-hidden className="mt-2 flex gap-1 text-center text-[12.5px] text-ink-3">{p.bars.map((b) => <span key={b[0]} className="flex-1 leading-tight">{b[0]}</span>)}</div>
        </div>
        <div className={cn(card, "p-5")}>
          <h3 className="text-[16px] font-medium">How people paid</h3>
          <div aria-hidden className="mt-4 flex h-2.5 gap-0.5 overflow-hidden rounded-full">{f.modes.map(([name, n], i) => <span key={name} className={cn("transition-[width] duration-700 ease-out-expo", shades[i])} style={{ width: `${(n / f.sales) * 100}%` }} />)}</div>
          <ul className="mt-2.5">
            {f.modes.map(([name, n], i) => <li key={name} className="flex items-center justify-between border-b border-line py-2 text-[15px] last:border-0"><span className="flex items-center gap-2.5"><i className={cn("size-2.5 rounded-[3px]", shades[i])} />{name}</span><span className="flex gap-3"><span className="num text-ink-3">{Math.round((n / f.sales) * 100)}%</span><span className="font-medium"><Amount paise={n * 100} decimals={false} /></span></span></li>)}
          </ul>
        </div>
      </div>

      <div className="mt-3.5 grid grid-cols-2 gap-3.5">
        <div className={cn(card, "p-5")}>
          <h3 className="text-[16px] font-medium">Expiring soon</h3>
          <ul className="mt-1.5">{expiring.map((e) => <li key={e.batch} className="flex items-center justify-between gap-4 border-b border-line py-2 last:border-0 last:pb-0"><span><span className="block text-[15px] font-medium">{e.name}</span><span className="block text-[13px] text-ink-3">Batch {e.batch}, exp {e.exp}, {e.qty} strips</span></span><span className={cn("num shrink-0 text-[15px] font-medium", e.days < 60 ? "text-red" : "text-amber")}>{e.days} days</span></li>)}</ul>
        </div>
        <div className={cn(card, "p-5")}>
          <h3 className="text-[16px] font-medium">Running low</h3>
          <ul className="mt-1.5">{low.map((l) => <li key={l.name} className="border-b border-line py-2 last:border-0 last:pb-0"><p className="flex justify-between gap-4 text-[15px]"><span className="font-medium">{l.name}</span><span className="num">{l.left} left <span className="text-ink-3">of {l.at}</span></span></p><div aria-hidden className="mt-2.5 mb-1 h-1.5 overflow-hidden rounded-full bg-soft-2"><div className={cn("h-full rounded-full", l.left / l.at < 0.28 ? "bg-red" : "bg-amber-pack")} style={{ width: `${(l.left / l.at) * 100}%` }} /></div></li>)}</ul>
        </div>
      </div>
    </>
  );
}

/** A look inside one area, from the same content as its feature page. */
function Area({ slug }: { slug: string }) {
  const m = moduleBySlug(slug)!;
  return (
    <>
      <h2 className="text-[32px] leading-tight tracking-[-0.03em]">{m.name}</h2>
      <p className="mt-2 max-w-[56ch] text-ink-2">{m.lead}</p>
      <div className={cn(card, "mt-6 p-6")}>
        <p className="flex flex-wrap justify-between gap-x-4 text-[15px]"><span className="font-medium">{m.sample.head}</span><span className="text-ink-3">{m.sample.side}</span></p>
        <ul className="mt-2">{m.sample.rows.map((r) => <li key={r.a} className="flex items-center justify-between gap-4 border-b border-line py-3.5"><span><span className="block font-medium">{r.a}</span>{r.note && <span className="block text-[14px] text-ink-3">{r.note}</span>}</span><span className="num shrink-0 text-right font-medium">{r.b}</span></li>)}</ul>
        <p className="flex items-center justify-between gap-4 pt-4"><span className="text-ink-2">{m.sample.total.a}</span><span className="num text-[22px] font-semibold tracking-[-0.03em]">{m.sample.total.b}</span></p>
      </div>
      <ul className="mt-6 grid grid-cols-2 gap-x-8 gap-y-4">{m.features.filter((x) => !x.planned).slice(0, 4).map((x) => <li key={x.t}><span className="block font-medium">{x.t}</span><span className="block text-[15px] text-ink-2">{x.d}</span></li>)}</ul>
      <ButtonLink href={`/features/${m.slug}/`} className="mt-6">Everything in {m.name === "GST" ? m.name : m.name.toLowerCase()}</ButtonLink>
    </>
  );
}
