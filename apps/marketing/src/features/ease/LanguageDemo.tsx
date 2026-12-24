"use client";

import { AnimatePresence, motion } from "motion/react";
import { words, type Lang } from "@/content/languages";
import { cn } from "@/lib/cn";

const lines = [["Paracetamol 650", "08/28", "2", "₹64.00"], ["Cetirizine 10", "03/28", "1", "₹38.00"], ["ORS sachet", "11/27", "4", "₹88.00"]];

/** One phrase of the screen. The old language leaves upwards while the new one arrives. */
function Word({ of, lang, i = 0, className }: { of: Record<Lang, string>; lang: Lang; i?: number; className?: string }) {
  return (
    <span className={cn("relative block overflow-hidden py-0.5", className)}>
      <AnimatePresence mode="popLayout" initial={false}>
        <motion.span key={lang} lang={lang} className="block truncate" initial={{ y: "110%", opacity: 0 }} animate={{ y: 0, opacity: 1 }} exit={{ y: "-110%", opacity: 0 }} transition={{ duration: 0.5, delay: i * 0.025, ease: [0.16, 1, 0.3, 1] }}>{of[lang]}</motion.span>
      </AnimatePresence>
    </span>
  );
}

/** The billing counter in the chosen language. Medicine names and amounts stay as they are, as in the app. */
export function LanguageScreen({ lang }: { lang: Lang }) {
  const menu = words.menu.en.map((_, i) => ({ en: words.menu.en[i]!, ta: words.menu.ta[i]!, hi: words.menu.hi[i]! }));
  return (
    <div className="grid grid-cols-[minmax(0,1fr)] select-none overflow-hidden rounded-panel bg-soft p-3 sm:grid-cols-[170px_minmax(0,1fr)] lg:max-xl:grid-cols-[minmax(0,1fr)] sm:gap-3 sm:p-4">
      <div className="hidden content-start gap-1 py-3 text-[15px] sm:grid lg:max-xl:hidden">
        {menu.map((m, i) => <div key={m.en} className={cn("rounded-row px-3.5 py-2", i === 1 ? "bg-green font-medium text-paper" : "text-ink-2")}><Word of={m} lang={lang} i={i} /></div>)}
      </div>
      <div className="rounded-card bg-paper p-4 sm:p-6">
        <div className="flex items-baseline justify-between gap-4 border-b border-line pb-3"><Word of={words.title} lang={lang} className="min-w-0 text-[20px] font-semibold tracking-[-0.02em] sm:text-[22px]" /><Word of={words.customer} lang={lang} i={2} className="min-w-0 text-[14px] max-sm:hidden text-ink-3" /></div>
        <div className="grid grid-cols-[minmax(0,1fr)_44px_68px] sm:grid-cols-[minmax(0,1fr)_76px_52px_76px] gap-x-2 pt-3 text-[15px]">
          {[words.medicine, words.expiry, words.qty, words.amount].map((w, i) => <Word key={w.en} of={w} lang={lang} i={i + 3} className={cn("pb-2 text-[13px] text-ink-3", i > 1 && "text-right", i === 1 && "max-sm:hidden")} />)}
          {lines.map((l) => l.map((c, i) => <span key={l[0]! + i} className={cn("num truncate border-t border-line py-2.5", i === 0 && "font-medium", i > 1 && "text-right", i === 1 && "max-sm:hidden")}>{c}</span>))}
        </div>
        <div className="mt-3 flex items-center justify-between gap-3 rounded-row bg-green-wash px-3 py-3 text-green max-sm:gap-1 sm:px-4"><Word of={words.toPay} lang={lang} i={7} className="min-w-0 font-medium max-sm:text-[12px] max-sm:tracking-[-0.03em]" /><span className="num text-[18px] sm:text-[24px] font-semibold tracking-[-0.03em]">₹190.00</span></div>
        <div className="mt-3 grid grid-cols-3 gap-2 text-center text-[13px] sm:text-[15px]">
          <div className="rounded-row bg-soft-2 px-1 py-2.5"><Word of={words.cash} lang={lang} i={8} /></div>
          <div className="rounded-row bg-soft px-1 py-2.5"><Word of={words.card} lang={lang} i={9} /></div>
          <div className="rounded-row bg-soft px-1 py-2.5"><Word of={words.hold} lang={lang} i={10} /></div>
        </div>
        <div className="mt-2 rounded-row bg-green px-3 py-3 text-center font-medium text-paper"><Word of={words.save} lang={lang} i={11} /></div>
      </div>
    </div>
  );
}
