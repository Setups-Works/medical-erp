"use client";

import { AnimatePresence, MotionConfig, motion } from "motion/react";
import { useEffect, useRef, useState } from "react";
import { Icon } from "@/components/ui/Icon";
import { answers, type Answer } from "@/content/assistant";
import { cn } from "@/lib/cn";

const ease = [0.16, 1, 0.3, 1] as const;
const unknown: Answer = { q: "", match: [], text: "This sample only knows the four questions beside it. In the app you can ask in your own words.", used: "No figures were looked up" };
const find = (q: string) => { const s = q.toLowerCase(); return [...answers].reverse().find((a) => a.match.some((m) => s.includes(m))) ?? unknown; };

/** Ask one of four questions, or type one. Words first, then the figures as a table, then what was read. */
export function AssistantDemo() {
  const [asked, setAsked] = useState(answers[0]!.q);
  const [a, setA] = useState<Answer | null>(answers[0]!);
  const [text, setText] = useState("");
  const timer = useRef<number>(0);
  useEffect(() => () => clearTimeout(timer.current), []);
  const ask = (q: string) => {
    if (!q.trim()) return;
    clearTimeout(timer.current);
    setAsked(q.trim());
    setText("");
    setA(null);
    timer.current = window.setTimeout(() => setA(find(q)), 750);
  };
  return (
    <MotionConfig reducedMotion="user">
      <div className="grid grid-cols-[minmax(0,1fr)] gap-4 rounded-panel bg-green-wash p-4 sm:p-6 lg:grid-cols-[minmax(0,4fr)_minmax(0,7fr)] lg:gap-6 lg:p-8">
        <div className="flex flex-col">
          <p className="px-1 text-[clamp(1.35rem,1.9vw,1.7rem)] leading-tight font-semibold tracking-[-0.03em]">Ask it something</p>
          <div role="group" aria-label="Questions to try" className="mt-4 grid gap-2">
            {answers.map((x) => <button key={x.q} type="button" aria-pressed={asked === x.q} onClick={() => ask(x.q)} className={cn("min-h-14 rounded-row px-4 py-3 text-left text-[16px] leading-snug font-medium transition-colors", asked === x.q ? "bg-green text-paper" : "bg-paper hover:bg-mint")}>{x.q}</button>)}
          </div>
          <form onSubmit={(e) => { e.preventDefault(); ask(text); }} className="mt-4 flex items-center gap-2 rounded-full bg-paper p-1.5 pl-5 focus-within:shadow-[inset_0_0_0_2px_var(--color-green)] lg:mt-auto">
            <input aria-label="Your question" value={text} onChange={(e) => setText(e.target.value)} maxLength={120} placeholder="Or type your own" className="h-11 min-w-0 grow bg-transparent outline-none placeholder:text-ink-3" />
            <button type="submit" aria-label="Ask" className="grid size-11 shrink-0 place-items-center rounded-full bg-ink text-paper transition-colors hover:bg-green"><Icon name="arrow" className="size-5 -rotate-90" /></button>
          </form>
        </div>
        <div aria-live="polite" className="flex min-h-[520px] flex-col rounded-card bg-paper p-5 sm:min-h-[440px] sm:p-7">
          <AnimatePresence mode="wait" initial={false}>
            <motion.div key={asked} initial={{ opacity: 0, y: 20 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0, y: -10, transition: { duration: 0.15 } }} transition={{ duration: 0.45, ease }} className="flex grow flex-col">
              <p className="max-w-[85%] self-end rounded-[22px] rounded-br-[6px] bg-green px-5 py-3 text-[17px] text-paper [overflow-wrap:anywhere]">{asked}</p>
              {!a ? (
                <p className="mt-6 flex items-center gap-3 text-ink-3">{[0, 1, 2].map((i) => <motion.span key={i} aria-hidden animate={{ opacity: [0.25, 1, 0.25] }} transition={{ duration: 0.9, repeat: Infinity, delay: i * 0.15 }} className="size-2.5 rounded-full bg-green" />)}Looking it up</p>
              ) : (
                <motion.div initial={{ opacity: 0, y: 16 }} animate={{ opacity: 1, y: 0 }} transition={{ duration: 0.5, ease }} className="mt-6 flex grow flex-col">
                  <p className="max-w-[54ch] text-[clamp(1.1rem,1.5vw,1.3rem)] leading-[1.42] font-medium tracking-[-0.012em]">{a.text}</p>
                  {a.link && <span className="mt-4 w-fit rounded-full px-5 py-2.5 text-[15px] font-medium text-green shadow-[inset_0_0_0_1.5px_var(--color-line)]">{a.link}</span>}
                  {a.card && (
                    <table className="num mt-5 w-full border-separate border-spacing-0 rounded-row bg-soft text-[15px]">
                      <caption className="pb-2 text-left text-[15px] text-ink-3">{a.card.title}</caption>
                      <thead><tr>{a.card.head.map((h, i) => <th key={h} scope="col" className={cn("px-3 pt-3.5 pb-1 font-normal text-ink-3 sm:px-5", i ? "text-right" : "text-left")}>{h}</th>)}</tr></thead>
                      <tbody>{a.card.rows.map((r, n) => <motion.tr key={r[0]} initial={{ opacity: 0, x: -12 }} animate={{ opacity: 1, x: 0 }} transition={{ delay: 0.12 + n * 0.08, duration: 0.45, ease }}>{r.map((c, i) => <td key={i} className={cn("border-t border-line px-3 py-3 sm:px-5", i ? "text-right" : "font-medium")}>{c}</td>)}</motion.tr>)}</tbody>
                      {a.card.total && <tfoot><tr><th scope="row" colSpan={a.card.head.length - 1} className="border-t border-line px-3 py-3.5 text-left font-medium sm:px-5">{a.card.total[0]}</th><td className="border-t border-line px-3 py-3.5 text-right text-[18px] font-semibold sm:px-5">{a.card.total[1]}</td></tr></tfoot>}
                    </table>
                  )}
                  <p className="mt-auto flex items-center gap-2 pt-5 text-[14px] text-ink-3"><Icon name="eye" className="size-4 shrink-0" />{a.card ? `Read from: ${a.used}` : a.used}</p>
                </motion.div>
              )}
            </motion.div>
          </AnimatePresence>
        </div>
      </div>
    </MotionConfig>
  );
}
