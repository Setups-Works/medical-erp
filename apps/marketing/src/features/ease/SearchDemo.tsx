"use client";

import { motion, useInView } from "motion/react";
import { useEffect, useId, useRef, useState } from "react";
import { useTyped } from "@/components/motion/useTyped";
import { Icon } from "@/components/ui/Icon";
import { Kbd } from "@/components/ui/Kbd";
import { cn } from "@/lib/cn";
import { hits, kinds } from "./searchData";

const TRY = ["pan", "kaveri", "1042", "expiry", "இருப்பு"];

/** The app's Ctrl K box on sample data: type, move with the arrows, and see what would open. */
export function SearchDemo() {
  const { ref, value, type } = useTyped("pan");
  const near = useInView(ref, { amount: 0.4 });
  const input = useRef<HTMLInputElement>(null);
  const list = useRef<HTMLUListElement>(null);
  const [at, setAt] = useState(0);
  const id = useId();
  const q = value.trim().toLowerCase();
  // Like the app: the menu answers from the first letter, records from the second.
  const found = kinds.flatMap((k) => hits.filter((h) => h.kind === k && (k === "Go to" ? !q || `${h.t} ${h.hint} ${h.also}`.toLowerCase().includes(q) : q.length > 1 && `${h.t} ${h.hint}`.toLowerCase().includes(q))));
  const now = found[Math.min(at, found.length - 1)];

  useEffect(() => {
    if (!near) return;
    const key = (e: KeyboardEvent) => { if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "k") { e.preventDefault(); input.current?.focus({ preventScroll: true }); input.current?.select(); } };
    window.addEventListener("keydown", key);
    return () => window.removeEventListener("keydown", key);
  }, [near]);
  // Keep the chosen row visible by moving the list only, never the page.
  useEffect(() => {
    const box = list.current, row = box?.querySelector<HTMLElement>("[aria-selected=true]");
    if (box && row) { const a = row.offsetTop, b = a + row.offsetHeight; if (a < box.scrollTop + 34) box.scrollTop = a - 34; else if (b > box.scrollTop + box.clientHeight) box.scrollTop = b - box.clientHeight; }
  }, [now]);

  const find = (v: string) => { type(v); setAt(0); };
  const onKeyDown = (e: React.KeyboardEvent) => {
    if ((e.key === "ArrowDown" || e.key === "ArrowUp") && found.length) { e.preventDefault(); setAt((Math.min(at, found.length - 1) + (e.key === "ArrowDown" ? 1 : -1) + found.length) % found.length); }
    if (e.key === "Escape") find("");
  };

  return (
    <div ref={ref}>
      <div className="overflow-hidden rounded-panel bg-paper shadow-float">
        <label className="flex h-[72px] items-center gap-4 border-b border-line px-5 sm:px-8">
          <Icon name="search" className="size-6 shrink-0 text-green" />
          <input ref={input} role="combobox" aria-label="Search the sample shop" aria-expanded={found.length > 0} aria-controls={`${id}l`} aria-activedescendant={now ? `${id}${found.indexOf(now)}` : undefined} value={value} onChange={(e) => find(e.target.value)} onKeyDown={onKeyDown}
            placeholder="Screens, medicines, people, bills" autoComplete="off" spellCheck={false} className="h-full min-w-0 flex-1 bg-transparent text-[20px] font-medium tracking-[-0.015em] outline-none placeholder:font-normal placeholder:text-ink-3" />
          <span className="max-sm:hidden"><Kbd keys={["Ctrl", "K"]} /></span>
        </label>
        <div className="grid grid-cols-[minmax(0,1fr)] md:grid-cols-[minmax(0,7fr)_minmax(0,5fr)]">
          <ul ref={list} id={`${id}l`} role="listbox" aria-label="Results" className="relative h-[clamp(280px,calc(100svh-425px),318px)] overflow-y-auto p-3 [scrollbar-width:none]">
            {kinds.map((k) => {
              const rows = found.filter((h) => h.kind === k);
              return rows.length > 0 && (
                <li key={k} role="presentation">
                  <p className="px-4 pt-2 pb-1 text-[14px] text-ink-3">{k}</p>
                  <ul role="presentation">
                    {rows.map((h) => (
                      <li key={h.t} id={`${id}${found.indexOf(h)}`} role="option" aria-selected={h === now} onClick={() => setAt(found.indexOf(h))} className={cn("flex min-h-12 cursor-pointer items-center justify-between gap-4 rounded-row px-4 py-2 transition-colors", h === now ? "bg-green text-paper" : "hover:bg-soft")}>
                        <span className="shrink-0 font-medium">{h.t}</span><span className={cn("truncate text-[14px]", h === now ? "text-mint" : "text-ink-3")}>{h.hint}</span>
                      </li>
                    ))}
                  </ul>
                </li>
              );
            })}
            {found.length === 0 && <li role="presentation" className="px-4 py-5 text-ink-2">{q.length < 2 ? "Type at least two letters for medicines, people and bills." : "Nothing in this sample matches that."}</li>}
          </ul>
          <div className="hidden bg-soft p-7 md:block">
            {now && (
              <motion.div key={now.t} initial={{ opacity: 0, y: 12 }} animate={{ opacity: 1, y: 0 }} transition={{ duration: 0.35, ease: [0.16, 1, 0.3, 1] }}>
                <p className="text-[24px] leading-tight font-semibold tracking-[-0.03em]">{now.t}</p>
                <dl className="mt-4">{now.rows.map(([a, b]) => <div key={a} className="flex justify-between gap-4 border-t border-line py-2.5 text-[16px]"><dt className="text-ink-3">{a}</dt><dd className="num text-right font-medium">{b}</dd></div>)}</dl>
              </motion.div>
            )}
          </div>
        </div>
      </div>
      <div className="mt-5 flex flex-wrap items-center justify-center gap-2"><span className="mr-1 text-[15px] text-ink-3">Try</span>{TRY.map((t) => <button key={t} type="button" onClick={() => find(t)} className={cn("min-h-10 rounded-full px-4 text-[15px] font-medium transition-colors", value === t ? "bg-green text-paper" : "bg-paper hover:bg-mint")}>{t}</button>)}</div>
    </div>
  );
}
