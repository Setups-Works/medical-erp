"use client";

import Link from "next/link";
import { useState } from "react";
import { SplitHeading } from "@/components/motion/SplitHeading";
import { useTrack } from "@/components/motion/useTrack";
import { ButtonLink } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { Sheet } from "@/components/ui/Sheet";
import { highlights } from "@/content/standouts";
import { HighlightArt } from "./HighlightArt";

const arrow = "grid size-12 place-items-center rounded-full bg-soft-2 transition-[background-color,opacity] hover:bg-line disabled:pointer-events-none disabled:opacity-40";

/** The standout features as a row of cards. A click opens a summary, which links to the page; without JavaScript the card is that link. */
export function Highlights() {
  const { track, active, atEnd, go, handlers } = useTrack(highlights.length);
  const [shown, setShown] = useState<number | null>(null);
  const h = shown === null ? null : highlights[shown]!;

  return (
    <section aria-labelledby="highlights" className="bg-soft py-16 md:py-20">
      <div className="wrap flex flex-wrap items-end justify-between gap-x-10 gap-y-4">
        <SplitHeading id="highlights" className="h-section max-w-[20ch]">Things you may not expect from pharmacy software</SplitHeading>
        <Link href="/different/" className="flex items-center gap-1.5 font-medium text-green hover:underline">See them all<Icon name="arrow" className="size-5" /></Link>
      </div>

      <ol ref={track} {...handlers} className="track mt-5 flex cursor-grab snap-x gap-4 overflow-x-auto py-3 select-none md:gap-5">
        {highlights.map((x, i) => (
          <li key={x.id} className="w-[84%] max-w-[372px] shrink-0 snap-start">
            <Link href={x.link.href} prefetch={false} aria-haspopup="dialog" onClick={(e) => { if (e.metaKey || e.ctrlKey || e.shiftKey) return; e.preventDefault(); setShown(i); }}
              className="group flex h-full min-h-[clamp(430px,calc(100svh-350px),500px)] flex-col rounded-panel bg-paper p-7 transition-transform duration-500 ease-out-expo hover:scale-[1.015] sm:p-8">
              <span className="text-[clamp(1.5rem,2vw,1.75rem)] leading-[1.14] font-semibold tracking-[-0.028em] text-balance">{x.t}</span>
              <span className="mt-3 text-ink-2">{x.d}</span>
              <span className="grid grow place-items-center py-5"><HighlightArt id={x.id} /></span>
              <span className="-mr-2 -mb-2 grid size-11 place-items-center self-end rounded-full bg-ink text-paper transition-colors group-hover:bg-green"><Icon name="plus" className="size-6" /></span>
            </Link>
          </li>
        ))}
      </ol>

      <div className="wrap mt-3 flex justify-end gap-3">
        <button type="button" aria-label="Previous" disabled={active === 0} onClick={() => go(active - 1)} className={arrow}><Icon name="chevron" className="size-6 rotate-90" /></button>
        <button type="button" aria-label="Next" disabled={atEnd} onClick={() => go(active + 1)} className={arrow}><Icon name="chevron" className="size-6 -rotate-90" /></button>
      </div>

      <Sheet open={h !== null} onClose={() => setShown(null)} title={h?.t ?? ""} className="max-w-[1080px]">
        {h && (
          <>
            <div className="grid gap-6 rounded-panel bg-soft p-5 sm:p-8 md:grid-cols-2 md:gap-10">
              <p className="self-center text-[clamp(1.25rem,2.1vw,1.7rem)] leading-[1.28] font-medium tracking-[-0.022em] text-ink-3"><strong className="font-semibold text-ink">{h.lead}</strong> {h.more}</p>
              <div className="grid min-h-[280px] place-items-center rounded-card bg-paper p-6"><HighlightArt id={h.id} /></div>
            </div>
            <ul className="mt-7 grid gap-x-8 gap-y-3 md:grid-cols-3">
              {h.points.map((p) => <li key={p} className="flex gap-3"><Icon name="check" className="mt-1 size-5 shrink-0 text-green" />{p}</li>)}
            </ul>
            <ButtonLink href={h.link.href} className="mt-8 max-sm:w-full">{h.link.label}<Icon name="arrow" /></ButtonLink>
          </>
        )}
      </Sheet>
    </section>
  );
}
