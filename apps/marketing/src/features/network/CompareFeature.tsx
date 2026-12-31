"use client";

import { AnimatePresence, motion, useInView, useReducedMotion } from "motion/react";
import { useEffect, useRef, useState } from "react";
import { Amount } from "@/components/motion/Amount";
import { SplitHeading } from "@/components/motion/SplitHeading";
import { ButtonLink } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { cn } from "@/lib/cn";
import { CompareSheet } from "./CompareSheet";
import { medicines, ranked, stockText } from "./offers";

const sample = medicines[0]!;
/** Quantities the picture steps through. Each has a different best distributor; it ends where the demo starts. */
const QUANTITIES = [20, 10, 5, 20];
const slide = { type: "spring", duration: 0.8, bounce: 0.12 } as const;

const points = [
  { t: "One real cost", d: "Discounts and free strips are worked in for the quantity you need, so a 10+1 and a flat 5% can be compared." },
  { t: "Stock you can trust", d: "Live from every distributor you link with. The others are compared from their price list, with its date." },
  { t: "One basket", d: "Choose the best for each medicine, and every distributor gets a separate order." },
];

/** Words on one side, a small ranking that reorders itself on the other. Pressing the card opens the working comparison. */
export function CompareFeature() {
  const [open, setOpen] = useState(false);
  const [step, setStep] = useState(0);
  const card = useRef<HTMLButtonElement>(null);
  const seen = useInView(card, { amount: 0.6 });
  const still = useReducedMotion();
  const qty = QUANTITIES[step]!;

  // One round each time the card comes into view, then it rests.
  useEffect(() => {
    if (still || open) return;
    if (!seen) return setStep(0);
    if (step === QUANTITIES.length - 1) return;
    const t = setTimeout(() => setStep(step + 1), 2200);
    return () => clearTimeout(t);
  }, [seen, still, open, step]);

  return (
    <section className="bg-soft py-16 md:py-20">
      <div className="wrap grid items-center gap-10 lg:grid-cols-2 lg:gap-[5vw]">
        <div>
          <SplitHeading className="h-section">Ask every distributor at once</SplitHeading>
          <p className="lead mt-5 max-w-[46ch]">No more ringing round for one medicine. Pick a medicine and a quantity to see who has it and what a strip really costs you.</p>
          <dl className="mt-7 grid gap-4">
            {points.map((p) => <div key={p.t} className="flex gap-3"><Icon name="check" className="mt-1 size-5 shrink-0 text-green" /><div><dt className="font-medium">{p.t}</dt><dd className="max-w-[50ch] text-ink-2">{p.d}</dd></div></div>)}
          </dl>
          <div className="mt-8 flex flex-wrap gap-3"><ButtonLink href="/network/">How the network works</ButtonLink><ButtonLink href="/network/#connect" variant="outline">Link with a code</ButtonLink></div>
        </div>

        <button ref={card} type="button" onClick={() => setOpen(true)} aria-haspopup="dialog" aria-label="Try it: compare distributors yourself" className="group flex w-full flex-col rounded-panel bg-paper p-5 text-left transition-transform duration-500 ease-out-expo hover:scale-[1.01] sm:p-9">
          <span className="text-[clamp(1.5rem,2.2vw,2rem)] leading-[1.14] font-semibold tracking-[-0.03em] text-balance">The best price depends on how many</span>
          <span className="mt-2.5 max-w-[46ch] text-ink-2">Buy more or less and a different distributor comes out cheapest. Try it with three medicines.</span>

          <span className="mt-7 flex items-center justify-between gap-4 border-b border-line pb-4">
            <span><span className="block text-[18px] font-medium">{sample.name}</span><span className="block text-[14px] text-ink-3">{sample.salt}</span></span>
            <span className="num flex items-baseline gap-1.5 overflow-hidden rounded-full bg-green-wash px-5 py-2 text-green">
              <AnimatePresence mode="popLayout" initial={false}>
                <motion.span key={step} initial={{ y: 24, opacity: 0 }} animate={{ y: 0, opacity: 1 }} exit={{ y: -24, opacity: 0 }} transition={slide} className="inline-block min-w-[1.3em] text-right text-[24px] leading-tight font-semibold">{qty}</motion.span>
              </AnimatePresence>
              <span className="text-[15px]">strips</span>
            </span>
          </span>

          <span className="relative mt-3 grid gap-1">
            {ranked(sample.offers, qty).map((o, i) => (
              <motion.span key={o.from} layout="position" transition={slide} className={cn("relative flex h-[68px] items-center justify-between gap-3 rounded-[20px] px-4 transition-colors duration-300 sm:px-5", i === 0 ? "z-10 bg-green text-paper" : "bg-paper")}>
                <span className="min-w-0"><span className="block truncate font-medium">{o.from}</span><span className={cn("block truncate text-[14px] transition-colors duration-300", i === 0 ? "text-mint" : "text-ink-3")}>{i === 0 ? "Best for you" : o.scheme ? `Buy ${o.scheme[0]}, get ${o.scheme[1]} free` : o.discount ? `${o.discount}% off` : stockText(o)}</span></span>
                <span className="shrink-0 text-[22px] font-semibold tracking-[-0.03em] sm:text-[25px]"><Amount paise={o.each} /></span>
              </motion.span>
            ))}
          </span>

          <span className="mt-5 flex items-center justify-between gap-4">
            <span className="text-[14px] text-ink-3">Real cost a strip. Sample names and prices.</span>
            <span className="grid size-11 shrink-0 place-items-center rounded-full bg-ink text-paper transition-colors group-hover:bg-green"><Icon name="plus" className="size-6" /></span>
          </span>
        </button>
      </div>

      <CompareSheet open={open} onClose={() => setOpen(false)} />
    </section>
  );
}
