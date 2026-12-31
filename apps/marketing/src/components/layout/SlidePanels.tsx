"use client";

import { AnimatePresence, MotionConfig, motion } from "motion/react";
import { useState } from "react";
import { ButtonLink } from "@/components/ui/Button";
import { Icon, type IconName } from "@/components/ui/Icon";
import { cn } from "@/lib/cn";

export type SlidePanel = { name: string; icon?: IconName; title: string; text: string; points?: readonly string[]; links?: { label: string; href: string }[]; art?: React.ReactNode };

/** A row of panels, one always open. On large screens the closed ones stand on edge with their name running up the side. */
export function SlidePanels({ panels, label }: { panels: SlidePanel[]; label: string }) {
  const [at, setAt] = useState(0);
  // Too many closed panels leave no room for the picture on a small laptop.
  const many = panels.length > 5;
  return (
    <MotionConfig reducedMotion="user">
      <ul aria-label={label} style={{ "--shut": panels.length - 1 } as React.CSSProperties} className="parts slim flex flex-col gap-3 lg:h-[clamp(430px,calc(100svh-300px),540px)] lg:flex-row">
        {panels.map((p, i) => {
          const open = i === at;
          return (
            <li key={p.name} data-open={open} className={cn("part group relative overflow-hidden rounded-panel transition-colors duration-500", open ? "bg-green-wash" : "bg-soft hover:bg-mint")}>
              <button type="button" aria-expanded={open} onClick={() => setAt(i)} className={cn("absolute inset-0 flex items-center gap-4 px-5 text-left transition-opacity duration-300 focus-visible:-outline-offset-4 lg:flex-col lg:justify-between lg:px-0 lg:py-6", open && "pointer-events-none opacity-0")}>
                <span className="grid size-12 shrink-0 place-items-center rounded-[16px] bg-paper text-green"><Icon name={p.icon ?? "plus"} className="size-6" /></span>
                <span className="grow text-[19px] font-semibold tracking-[-0.022em] lg:grow-0 lg:rotate-180 lg:[writing-mode:vertical-rl]">{p.name}</span>
                <Icon name="plus" className="size-6 shrink-0 text-green lg:hidden" />
              </button>
              <AnimatePresence initial={false}>
                {open && (
                  <motion.div key="open" initial={{ opacity: 0 }} animate={{ opacity: 1, transition: { duration: 0.45, delay: 0.12 } }} exit={{ opacity: 0, transition: { duration: 0.18 } }} className={cn("part-body absolute inset-y-0 left-0 grid content-between gap-5 p-6 sm:p-8 md:grid-cols-2 md:content-stretch md:items-center md:gap-8 lg:p-9", many && "lg:max-xl:grid-cols-1 xl:grid-cols-[minmax(0,1.2fr)_minmax(0,1fr)]")}>
                    <div className="flex h-full flex-col items-start">
                      <p className="flex items-center gap-3 text-[17px] font-medium text-green"><Icon name={p.icon ?? "check"} className="size-6" />{p.name}</p>
                      <h3 className="mt-3 text-[clamp(1.55rem,2.4vw,2.2rem)] leading-[1.07] tracking-[-0.036em] md:mt-auto">{p.title}</h3>
                      <p className="mt-3 text-[16px] leading-[1.5] text-ink-2 sm:text-[17px]">{p.text}</p>
                      {p.points && <ul className="mt-4 hidden gap-1.5 text-[16px] md:grid lg:[@media(max-height:760px)]:hidden">{p.points.map((x) => <li key={x} className="flex gap-2.5"><Icon name="check" className="mt-0.5 size-5 shrink-0 text-green" />{x}</li>)}</ul>}
                      {p.links && <p className="mt-5 flex flex-wrap gap-2">{p.links.map((l, n) => <ButtonLink key={l.href} href={l.href} variant={n ? "outline" : "primary"} className="min-h-11 px-5 text-[15px]">{l.label}</ButtonLink>)}</p>}
                    </div>
                    <div className={cn("w-full max-md:mx-auto max-md:max-w-[350px]", many && "lg:max-xl:hidden")}>{p.art}</div>
                  </motion.div>
                )}
              </AnimatePresence>
            </li>
          );
        })}
      </ul>
    </MotionConfig>
  );
}
