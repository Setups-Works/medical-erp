"use client";

import { AnimatePresence, motion } from "motion/react";
import { useEffect, useRef, useState } from "react";
import { Amount } from "@/components/motion/Amount";
import { Button } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { Tag, TotalBar } from "@/components/ui/Panel";
import { Segmented } from "@/components/ui/Segmented";
import { cn } from "@/lib/cn";
import { gsap, prefersMotion } from "@/lib/gsap";
import { gstInside, rupees } from "@/lib/money";
import { GST_RATE, items, type Item } from "./items";

type Line = { item: Item; qty: number };
const DISCOUNTS = [{ value: "0", label: "None" }, { value: "5", label: "5%" }, { value: "10", label: "10%" }] as const;
const PAY = [{ value: "Cash", label: "Cash" }, { value: "UPI", label: "UPI" }, { value: "Card", label: "Card" }] as const;

/** A working counter on sample medicines: search, quantities, prescription, discount, payment and a printed slip. */
export function PosDemo() {
  const [query, setQuery] = useState("");
  const [cursor, setCursor] = useState(0);
  const [lines, setLines] = useState<Line[]>([{ item: items[0]!, qty: 1 }]);
  const [discount, setDiscount] = useState<(typeof DISCOUNTS)[number]["value"]>("0");
  const [pay, setPay] = useState<(typeof PAY)[number]["value"]>("Cash");
  const [rx, setRx] = useState(false);
  const [saved, setSaved] = useState(false);
  const [message, setMessage] = useState("");
  const search = useRef<HTMLInputElement>(null);
  const slip = useRef<HTMLDivElement>(null);

  const q = query.trim().toLowerCase();
  const found = (q ? items.filter((i) => `${i.name} ${i.salt}`.toLowerCase().includes(q)) : items).slice(0, 5);
  const gross = lines.reduce((n, l) => n + l.item.mrp * l.qty, 0);
  const off = Math.round((gross * Number(discount)) / 100);
  const total = gross - off;
  const needsRx = lines.some((l) => l.item.rx) && !rx;

  const add = (item: Item | undefined) => {
    if (!item) return;
    setLines((all) => (all.some((l) => l.item.id === item.id) ? all.map((l) => (l.item.id === item.id ? { ...l, qty: l.qty + 1 } : l)) : [...all, { item, qty: 1 }]));
    setQuery("");
    setCursor(0);
    setMessage(`${item.name} added`);
    search.current?.focus({ preventScroll: true });
  };
  const step = (id: string, by: number) => setLines((all) => all.map((l) => (l.item.id === id ? { ...l, qty: Math.min(99, l.qty + by) } : l)).filter((l) => l.qty > 0));
  const save = () => {
    if (!lines.length) return setMessage("Add a medicine first");
    if (needsRx) return setMessage("Record the prescription before saving");
    setMessage(`Bill saved, ${rupees(total)} by ${pay}`);
    setSaved(true);
  };
  const reset = () => {
    setSaved(false); setLines([]); setRx(false); setDiscount("0"); setPay("Cash"); setMessage("New bill");
    requestAnimationFrame(() => search.current?.focus({ preventScroll: true }));
  };

  // The slip comes out of the printer in short steps, like thermal paper.
  useEffect(() => {
    if (saved && slip.current && prefersMotion()) gsap.fromTo(slip.current, { yPercent: -100 }, { yPercent: 0, duration: 1.6, ease: "steps(18)" });
  }, [saved]);

  const onKeyDown = (e: React.KeyboardEvent) => {
    if (saved) return;
    if (e.key === "F2") { e.preventDefault(); search.current?.focus(); }
    if (e.key === "F9") { e.preventDefault(); setPay((p) => PAY[(PAY.findIndex((x) => x.value === p) + 1) % PAY.length]!.value); }
    if (e.key === "F10") { e.preventDefault(); save(); }
  };
  const onSearchKey = (e: React.KeyboardEvent) => {
    if (e.key === "ArrowDown" || e.key === "ArrowUp") {
      e.preventDefault();
      setCursor((c) => (found.length ? (c + (e.key === "ArrowDown" ? 1 : -1) + found.length) % found.length : 0));
    }
    if (e.key === "Enter") { e.preventDefault(); add(found[cursor]); }
    if (e.key === "Escape") setQuery("");
  };

  return (
    <div onKeyDown={onKeyDown} className="rounded-panel bg-soft p-3 sm:p-6">
      <p aria-live="polite" className="sr-only">{message}</p>
      {saved ? (
        <div className="grid min-h-[560px] items-center gap-8 md:grid-cols-2">
          <div className="mx-auto w-full max-w-[340px]">
            <div className="relative z-10 h-7 rounded-full bg-ink p-2.5"><div className="h-full rounded-full bg-green-edge" /></div>
            <div className="-mt-3.5 overflow-hidden px-4 pb-4">
              <div ref={slip} className="bg-paper px-5 pt-8 pb-6 font-mono text-[13px] shadow-float">
                <p className="text-center text-[15px] font-medium">Sample Pharmacy</p>
                <p className="mb-4 text-center text-ink-3">Practice bill, not a tax invoice</p>
                {lines.map((l) => (
                  <div key={l.item.id} className="mt-2"><p>{l.item.name}</p><p className="num flex justify-between text-ink-2"><span>{l.item.batch} {l.item.exp} × {l.qty}</span><span>{rupees(l.item.mrp * l.qty)}</span></p></div>
                ))}
                <div className="num mt-4 border-t border-dashed border-ink-3 pt-3">
                  {off > 0 && <p className="flex justify-between"><span>Discount</span><span>{rupees(-off)}</span></p>}
                  <p className="flex justify-between"><span>GST included</span><span>{rupees(gstInside(total, GST_RATE))}</span></p>
                  <p className="mt-1 flex justify-between text-[17px] font-semibold"><span>Total</span><span>{rupees(total)}</span></p>
                  <p className="mt-1 text-ink-2">Paid by {pay}</p>
                </div>
              </div>
            </div>
          </div>
          <div className="px-3 pb-6">
            <h3 className="h-section">Billed and printed</h3>
            <p className="lead mt-4 max-w-[36ch]">In the real thing, the stock, the voucher and the tax entry would be done by now as well.</p>
            <Button className="mt-7" onClick={reset} autoFocus>Start a new bill</Button>
          </div>
        </div>
      ) : (
        <div className="grid grid-cols-1 gap-4 lg:grid-cols-[minmax(0,1.65fr)_minmax(0,1fr)]">
          <div className="rounded-card bg-paper p-4 sm:p-5">
            <label className="flex items-center gap-3 rounded-row bg-soft px-4 focus-within:shadow-[inset_0_0_0_2px_var(--color-green)]">
              <Icon name="search" className="size-5 text-ink-3" /><span className="sr-only">Find a medicine</span>
              <input ref={search} value={query} onChange={(e) => { setQuery(e.target.value); setCursor(0); }} onKeyDown={onSearchKey} placeholder="Medicine or salt"
                className="h-14 min-w-0 flex-1 bg-transparent text-[17px] outline-none placeholder:text-ink-3" autoComplete="off" spellCheck={false} />
              <kbd className="hidden rounded-[6px] bg-soft-2 px-2 py-0.5 text-[13px] sm:block">F2</kbd>
            </label>
            <ul className="mt-2 grid gap-0.5" aria-label="Medicines">
              {found.map((i, n) => (
                <li key={i.id}>
                  <button type="button" onClick={() => add(i)} onMouseEnter={() => setCursor(n)} className={cn("flex w-full items-center justify-between gap-3 rounded-[10px] px-4 py-2 text-left text-[15px]", n === cursor && "bg-green-wash")}>
                    <span><span className="font-medium">{i.name}</span> <span className="text-ink-3 max-sm:block">{i.pack}</span></span>
                    <span className="flex items-center gap-3">{i.rx && <Tag tone="amber">Rx</Tag>}<span className="num">{rupees(i.mrp)}</span></span>
                  </button>
                </li>
              ))}
              {!found.length && <li className="px-4 py-3 text-[15px] text-ink-3">Nothing here by that name. Try “cef” or “para”.</li>}
            </ul>
            <div className="mt-4 min-h-[215px] border-t border-line pt-2">
              <AnimatePresence initial={false}>
                {lines.map((l) => (
                  <motion.div key={l.item.id} layout initial={{ opacity: 0, height: 0 }} animate={{ opacity: 1, height: "auto" }} exit={{ opacity: 0, height: 0 }} transition={{ duration: 0.25 }} className="overflow-hidden">
                    <div className="flex items-center justify-between gap-x-3 gap-y-2 border-b border-line py-3 max-sm:flex-wrap">
                      <span className="min-w-0 max-sm:w-full"><span className="block font-medium">{l.item.name}</span>
                        <span className={cn("text-[14px]", l.item.near ? "text-amber" : "text-ink-3")}>Batch {l.item.batch}, exp {l.item.exp}{l.item.near && ", near expiry"}</span></span>
                      <span className="flex shrink-0 items-center gap-1 max-sm:w-full sm:gap-2">
                        <button type="button" aria-label={`One less ${l.item.name}`} onClick={() => step(l.item.id, -1)} className="grid size-10 place-items-center rounded-full bg-soft hover:bg-soft-2"><Icon name="minus" className="size-4" /></button>
                        <span className="num w-6 text-center font-medium">{l.qty}</span>
                        <button type="button" aria-label={`One more ${l.item.name}`} onClick={() => step(l.item.id, 1)} className="grid size-10 place-items-center rounded-full bg-soft hover:bg-soft-2"><Icon name="plus" className="size-4" /></button>
                        <span className="num ml-auto w-[82px] text-right font-medium">{rupees(l.item.mrp * l.qty)}</span>
                      </span>
                    </div>
                  </motion.div>
                ))}
              </AnimatePresence>
              {!lines.length && <p className="py-14 text-center text-ink-3">An empty bill. Add a medicine from the list.</p>}
            </div>
          </div>
          <div className="flex flex-col gap-3">
            {lines.some((l) => l.item.rx) && (
              <div className={cn("rounded-card p-5", rx ? "bg-green-wash" : "bg-amber-wash")}>
                <p className="font-medium">{rx ? "Prescription recorded" : "Prescription needed"}</p>
                <p className="mt-1 text-[15px] text-ink-2">{rx ? "Sample doctor, prescription 118." : "This bill has a Schedule H1 medicine."}</p>
                {!rx && <button type="button" onClick={() => { setRx(true); setMessage("Prescription recorded"); }} className="mt-3 min-h-11 rounded-full bg-ink px-5 text-[15px] font-medium text-paper">Use a sample prescription</button>}
              </div>
            )}
            <div className="rounded-card bg-paper p-5"><p className="mb-3 font-medium">Discount</p><Segmented label="Discount" options={DISCOUNTS} value={discount} onChange={setDiscount} /></div>
            <div className="rounded-card bg-paper p-5"><p className="mb-3 flex justify-between font-medium">Payment <kbd className="hidden rounded-[6px] bg-soft-2 px-2 py-0.5 text-[13px] font-normal sm:block">F9</kbd></p><Segmented label="Payment" options={PAY} value={pay} onChange={setPay} /></div>
            <div className="mt-auto">
              <dl className="num grid gap-1.5 px-2 text-[15px] text-ink-2">
                <div className="flex justify-between"><dt>Items</dt><dd>{rupees(gross)}</dd></div>
                {off > 0 && <div className="flex justify-between"><dt>Discount</dt><dd>{rupees(-off)}</dd></div>}
                <div className="flex justify-between"><dt>GST included</dt><dd>{rupees(gstInside(total, GST_RATE))}</dd></div>
              </dl>
              <TotalBar a="Total" b={<Amount paise={total} />} />
              <Button onClick={save} className="mt-3 w-full">Save and print <kbd className="hidden rounded-[6px] bg-green-lift px-2 py-0.5 text-[13px] sm:block">F10</kbd></Button>
              <p className="mt-2 min-h-6 text-center text-[14px] text-amber" aria-hidden>{needsRx && message.startsWith("Record") ? message : ""}</p>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
