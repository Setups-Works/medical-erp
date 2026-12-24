"use client";

import { AnimatePresence, MotionConfig, motion } from "motion/react";
import { useState } from "react";
import { Button } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { Tag } from "@/components/ui/Panel";
import { fileRows, fileTotal, sources } from "@/content/connect";
import { cn } from "@/lib/cn";

const ease = [0.16, 1, 0.3, 1] as const;
const steps = ["Headings matched", "Rows checked", "Approved"];
const count = (n: number) => n.toLocaleString("en-IN");

/** Choose the old software, see its headings land on ours, check the rows, approve the good ones. */
export function SwitchDemo() {
  const [at, setAt] = useState(0);
  const [step, setStep] = useState(0);
  const s = sources[at]!;
  const bad = fileTotal.rows - fileTotal.good;
  const pick = (i: number) => { setAt(i); setStep(0); };
  const says = [
    { t: `A medicine list from ${at === 5 ? "a spreadsheet" : s.name}`, d: "Each heading goes where it belongs. Anything unknown is listed, never guessed." },
    { t: `${count(fileTotal.good)} ready, ${bad} to fix`, d: "Nothing has been saved yet. Fix the two in a small file of their own." },
    { t: `${count(fileTotal.good)} medicines added`, d: "Your old software hasn’t been touched. Keep it until you’re sure." },
  ][step]!;
  return (
    <MotionConfig reducedMotion="user">
      <div className="grid grid-cols-[minmax(0,1fr)] gap-4 rounded-panel bg-soft p-4 sm:p-6 lg:grid-cols-[minmax(0,3fr)_minmax(0,8fr)] lg:gap-6 lg:p-8">
        <div>
          <p className="px-1 text-[17px] font-medium">What do you use now?</p>
          <div role="group" aria-label="Your software now" className="mt-3 grid grid-cols-2 gap-2 lg:grid-cols-1">
            {sources.map((x, i) => (
              <button key={x.name} type="button" aria-pressed={i === at} onClick={() => pick(i)} className={cn("flex min-h-[60px] items-center justify-between gap-2 rounded-row px-4 text-left text-[17px] font-medium transition-colors", i === at ? "bg-green text-paper" : "bg-paper hover:bg-mint")}>{x.name}<Icon name="arrow" className={cn("size-5 transition-opacity max-sm:hidden", i === at ? "opacity-100" : "opacity-0")} /></button>
            ))}
          </div>
        </div>
        <div className="flex min-h-[560px] flex-col rounded-card bg-paper p-5 sm:min-h-[480px] sm:p-8">
          <ol className="flex gap-2 text-[14px] sm:text-[15px]">{steps.map((x, i) => <li key={x} aria-current={i === step ? "step" : undefined} className={cn("grow border-t-2 pt-2 transition-colors duration-500", i <= step ? "border-green font-medium text-green" : "border-line text-ink-3")}>{x}</li>)}</ol>
          <div className="mt-5 flex flex-col justify-between gap-4 sm:flex-row sm:items-end">
            <div aria-live="polite"><p className="text-[clamp(1.4rem,2.3vw,2rem)] leading-tight font-semibold tracking-[-0.034em]">{says.t}</p><p className="mt-1.5 max-w-[52ch] text-[16px] text-ink-2">{says.d}</p></div>
            <Button onClick={() => setStep((step + 1) % 3)} className="shrink-0 max-sm:w-full">{["Check the rows", `Approve ${count(fileTotal.good)}`, "Start again"][step]}</Button>
          </div>
          <div className="mt-6 grow">
            <AnimatePresence mode="wait" initial={false}>
              {step === 0 ? (
                <motion.ul key={s.name} exit={{ opacity: 0, transition: { duration: 0.15 } }} className="grid gap-2">
                  {s.cols.map(([theirs, ours, sample], i) => (
                    <motion.li key={theirs} initial={{ opacity: 0, x: -26 }} animate={{ opacity: 1, x: 0 }} transition={{ delay: i * 0.08, duration: 0.5, ease }} className="grid grid-cols-[minmax(0,1fr)_28px_minmax(0,1fr)] items-center gap-2 sm:grid-cols-[minmax(0,1fr)_56px_minmax(0,1.3fr)]">
                      <span className="rounded-row bg-soft px-3 py-3.5 font-mono text-[14px] sm:px-4 sm:text-[15px]">{theirs}</span>
                      <Icon name="arrow" className="mx-auto size-5 text-green" />
                      <span className="flex min-h-[52px] items-center justify-between gap-3 rounded-row bg-green-wash px-3 py-2 text-[16px] sm:px-4"><span className="font-medium">{ours}</span><span className="truncate text-[14px] text-ink-2 max-sm:hidden">{sample}</span></span>
                    </motion.li>
                  ))}
                  {s.cols.length < 4 && <li className="mt-2 max-w-[58ch] text-[16px] text-ink-2">An accounts package rarely knows salts, packs or batches. Add those columns to the file, or pick the medicines from our list.</li>}
                </motion.ul>
              ) : (
                <motion.ul key="rows" exit={{ opacity: 0, transition: { duration: 0.15 } }} className="grid gap-2">
                  {fileRows.map((r, i) => (
                    <motion.li key={i} initial={{ opacity: 0, y: 14 }} animate={{ opacity: 1, y: 0 }} transition={{ delay: i * 0.07, duration: 0.45, ease }} className={cn("flex min-h-[52px] items-center justify-between gap-3 rounded-row px-4 py-2 text-[16px]", r.problem ? "bg-amber-wash" : "bg-soft")}>
                      <span className="min-w-0"><span className="font-medium">{r.name}</span><span className={cn("block text-[14px] sm:ml-3 sm:inline", r.problem ? "text-amber" : "text-ink-3")}>{r.problem ?? r.pack}</span></span>
                      <Tag tone={r.problem ? "amber" : "green"}>{r.problem ? "To fix" : step === 2 ? "Added" : "Ready"}</Tag>
                    </motion.li>
                  ))}
                </motion.ul>
              )}
            </AnimatePresence>
          </div>
          <p className="mt-5 text-[14px] text-ink-3">Example headings and a made-up file. The software names belong to their makers, who aren’t connected with us.</p>
        </div>
      </div>
    </MotionConfig>
  );
}
