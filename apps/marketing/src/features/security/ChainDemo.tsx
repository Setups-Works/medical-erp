"use client";

import { MotionConfig, motion } from "motion/react";
import { useState } from "react";
import { Button } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { cn } from "@/lib/cn";

const ENTRIES = [
  { who: "Anbu, counter 1", what: "Saved bill 417", value: "₹190.00", altered: "₹90.00" },
  { who: "Kavitha, manager", what: "Approved a discount", value: "8%", altered: "3%" },
  { who: "Anbu, counter 1", what: "Cancelled bill 409", value: "₹320.00", altered: "₹0.00" },
  { who: "Selvi, stock", what: "Counted batch PX204", value: "18", altered: "28" },
];

/** Every entry carries the seal of the one before it. Change one and the chain no longer closes from there on. */
export function ChainDemo() {
  const [hit, setHit] = useState<number | null>(null);
  const broken = hit !== null;
  return (
    <MotionConfig reducedMotion="user">
      <div className={cn("rounded-panel p-4 transition-colors duration-700 sm:p-6 lg:p-8", broken ? "bg-red-wash" : "bg-green-wash")}>
        <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-end">
          <div aria-live="polite">
            <p className="text-[clamp(1.5rem,2.7vw,2.3rem)] leading-tight font-semibold tracking-[-0.036em]">{broken ? "Someone changed the past" : "Every link holds"}</p>
            <p className="mt-1.5 max-w-[56ch] text-ink-2">{broken ? `The seal on “${ENTRIES[hit]!.what.toLowerCase()}” no longer fits. Everything after it is in doubt, and the check says so.` : "Play the thief. Press an entry to change it quietly."}</p>
          </div>
          <Button variant="outline" onClick={() => setHit(null)} disabled={!broken} className="self-start bg-paper sm:self-auto">Put it back</Button>
        </div>
        <ol className="mt-7 flex flex-col lg:flex-row">
          {ENTRIES.map((e, i) => {
            const mine = hit === i;
            const off = broken && i >= hit;
            return (
              <li key={e.what} className="flex min-w-0 flex-1 flex-col lg:flex-row lg:items-center">
                {i > 0 && (
                  <motion.span aria-hidden animate={{ rotate: off ? 24 : 0, opacity: off ? 0.55 : 1 }} transition={{ type: "spring", duration: 0.6, bounce: 0.4 }} className={cn("mx-auto -my-1 grid size-10 shrink-0 place-items-center lg:-mx-1.5 lg:my-0", off ? "text-red" : "text-green")}><Icon name="link" className="size-7 -rotate-45 lg:rotate-0" /></motion.span>
                )}
                <motion.button type="button" aria-pressed={mine} onClick={() => setHit(mine ? null : i)} animate={{ y: mine ? 14 : 0, rotate: mine ? -1.5 : 0 }} transition={{ type: "spring", duration: 0.7, bounce: 0.35 }}
                  className={cn("flex w-full min-w-0 grow flex-row items-center justify-between gap-4 rounded-card bg-paper p-5 text-left transition-shadow duration-300 lg:h-[220px] lg:flex-col lg:items-start", mine && "shadow-[inset_0_0_0_2px_var(--color-red)]")}>
                  <span><span className="block text-[18px] leading-tight font-semibold tracking-[-0.02em]">{e.what}</span><span className="mt-1 block text-[15px] text-ink-3">{e.who}</span></span>
                  <span className="max-lg:text-right"><span className={cn("num block text-[26px] font-semibold tracking-[-0.03em]", mine && "text-red")}>{mine ? e.altered : e.value}</span><span className={cn("mt-1 flex items-center gap-1.5 text-[14px]", off ? "text-red" : "text-green")}><Icon name={off ? "close" : "check"} className="size-4" />{off ? "Doesn’t fit" : "Sealed"}</span></span>
                </motion.button>
              </li>
            );
          })}
        </ol>
      </div>
    </MotionConfig>
  );
}
