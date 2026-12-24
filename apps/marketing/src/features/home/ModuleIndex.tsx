"use client";

import { AnimatePresence, MotionConfig, motion } from "motion/react";
import { useState } from "react";
import { SplitHeading } from "@/components/motion/SplitHeading";
import { ButtonLink } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { moduleBySlug } from "@/content/modules";
import { cn } from "@/lib/cn";
import { ModuleArt, ModuleIcon } from "./ModuleArt";

/** The twelve modules by the job they do. A new module needs a place here. */
const jobs = [
  { name: "Sell", text: "Bills, trade orders, regulars", slugs: ["billing", "wholesale", "customers"] },
  { name: "Stock", text: "Batches, buying, medicines", slugs: ["inventory", "purchase", "catalogue"] },
  { name: "Money", text: "Books, tax, figures", slugs: ["accounting", "gst", "reports"] },
  { name: "Control", text: "Rules, access, offline", slugs: ["compliance", "administration", "offline-desktop"] },
].map((j) => ({ name: j.name, text: j.text, parts: j.slugs.map((s) => moduleBySlug(s)!) }));

const ease = [0.16, 1, 0.3, 1] as const;

/** Four jobs, three panels each. One panel is always open; the others slide open in its place. */
export function ModuleIndex() {
  const [job, setJob] = useState(0);
  const [at, setAt] = useState(0);

  return (
    <MotionConfig reducedMotion="user">
      <section aria-labelledby="parts" className="wrap py-14 md:py-20">
        <SplitHeading id="parts" className="h-section">One shop, twelve moving parts</SplitHeading>
        <p className="lead mt-3">They share the same medicines, customers and stock, so you enter things once.</p>

        <div role="group" aria-label="Choose a job" className="mt-7 grid grid-cols-4 gap-2 sm:gap-5">
          {jobs.map((j, i) => (
            <button key={j.name} type="button" aria-pressed={i === job} onClick={() => { setJob(i); setAt(0); }} className={cn("relative flex flex-col justify-start border-t-2 border-line pt-3 pb-1 text-left transition-colors duration-300", i === job ? "text-green" : "text-ink-3 hover:text-ink")}>
              {i === job && <motion.span layoutId="job-line" transition={{ type: "spring", duration: 0.7, bounce: 0.12 }} className="absolute inset-x-0 -top-0.5 h-0.5 bg-green" />}
              <span className="block text-[18px] leading-tight font-semibold tracking-[-0.025em] sm:text-[24px]">{j.name}</span>
              <span className="mt-1 hidden text-[15px] leading-snug md:block">{j.text}</span>
            </button>
          ))}
        </div>

        <motion.ul key={job} initial={{ opacity: 0, y: 22 }} animate={{ opacity: 1, y: 0 }} transition={{ duration: 0.6, ease }} className="parts mt-5 flex flex-col gap-3 lg:h-[clamp(410px,calc(100svh-340px),540px)] lg:flex-row lg:gap-4">
          {jobs[job]!.parts.map((m, i) => {
            const open = i === at;
            return (
              <li key={m.slug} data-open={open} className={cn("part group relative overflow-hidden rounded-panel transition-colors duration-500", open ? "bg-green-wash" : "bg-soft hover:bg-mint")}>
                <button type="button" aria-expanded={open} onClick={() => setAt(i)} className={cn("absolute inset-0 flex items-center gap-4 px-5 text-left transition-opacity duration-300 focus-visible:-outline-offset-4 lg:flex-col lg:items-start lg:justify-between lg:p-5", open && "pointer-events-none opacity-0")}>
                  <ModuleIcon slug={m.slug} className="bg-paper text-green" />
                  <span className="flex grow items-center justify-between gap-3 lg:w-full lg:grow-0 lg:items-end"><span className="text-[19px] leading-[1.15] font-semibold tracking-[-0.022em] lg:text-[18px]">{m.name}</span><Icon name="plus" className="size-6 shrink-0 text-green lg:absolute lg:top-8 lg:right-5" /></span>
                </button>
                <AnimatePresence initial={false}>
                  {open && (
                    <motion.div key="open" initial={{ opacity: 0 }} animate={{ opacity: 1, transition: { duration: 0.45, delay: 0.12 } }} exit={{ opacity: 0, transition: { duration: 0.18 } }} className="part-body absolute inset-y-0 left-0 grid content-between gap-4 p-5 sm:p-7 md:grid-cols-[minmax(0,5fr)_minmax(0,7fr)] md:content-stretch md:items-center md:gap-7 lg:p-9">
                      <div className="flex h-full flex-col items-start">
                        <ModuleIcon slug={m.slug} className="bg-green text-paper max-md:hidden [@media(max-height:780px)]:hidden" />
                        <h3 className="text-[clamp(1.6rem,2.5vw,2.15rem)] leading-[1.08] tracking-[-0.034em] md:mt-auto">{m.name}</h3>
                        <p className="mt-2 text-[16px] leading-[1.48] text-ink-2">{m.lead}</p>
                        <ul className="mt-4 hidden gap-1.5 text-[16px] md:grid lg:max-xl:hidden">
                          {m.features.filter((f) => !f.planned).slice(0, 3).map((f) => <li key={f.t} className="flex gap-2.5"><Icon name="check" className="mt-0.5 size-5 shrink-0 text-green" />{f.t}</li>)}
                        </ul>
                        <ButtonLink href={`/features/${m.slug}/`} className="mt-4 md:mt-6" aria-label={`See more about ${m.name}`}>See more<Icon name="arrow" /></ButtonLink>
                      </div>
                      <div aria-hidden className="fit-stage w-full max-md:mx-auto max-md:max-w-[340px]">
                        <motion.div className="fit-inner" initial="hide" animate="show" variants={{ hide: {}, show: { transition: { delayChildren: 0.15, staggerChildren: 0.07 } } }}><ModuleArt slug={m.slug} /></motion.div>
                      </div>
                    </motion.div>
                  )}
                </AnimatePresence>
              </li>
            );
          })}
        </motion.ul>
      </section>
    </MotionConfig>
  );
}
