"use client";

import Link from "next/link";
import { SplitHeading } from "@/components/motion/SplitHeading";
import { useTrack } from "@/components/motion/useTrack";
import { Icon, type IconName } from "@/components/ui/Icon";
import { cn } from "@/lib/cn";

export type TrackCard = { t: string; d: string; icon?: IconName; href?: string; tag?: string };
const arrow = "grid size-12 place-items-center rounded-full bg-soft-2 transition-[background-color,opacity] hover:bg-line disabled:pointer-events-none disabled:opacity-40";
const look = "group flex h-full min-h-[300px] flex-col justify-between gap-8 rounded-panel bg-paper p-7 transition-transform duration-500 ease-out-expo hover:scale-[1.015] sm:min-h-[340px]";

/** A section whose cards slide sideways: drag, swipe, scroll or use the arrows. */
export function CardTrack({ title, text, cards, id }: { title: string; text?: string; cards: TrackCard[]; id?: string }) {
  const { track, active, atEnd, go, handlers } = useTrack(cards.length);
  return (
    <section id={id} className="bg-soft py-14 md:py-20">
      <div className="wrap flex items-end justify-between gap-8">
        <div><SplitHeading className="h-section max-w-[24ch]">{title}</SplitHeading>{text && <p className="lead mt-3 max-w-[58ch]">{text}</p>}</div>
        <div className="flex shrink-0 gap-3 max-md:hidden">
          <button type="button" aria-label="Previous" disabled={active === 0} onClick={() => go(active - 1)} className={arrow}><Icon name="chevron" className="size-6 rotate-90" /></button>
          <button type="button" aria-label="Next" disabled={atEnd} onClick={() => go(active + 1)} className={arrow}><Icon name="chevron" className="size-6 -rotate-90" /></button>
        </div>
      </div>
      <ol ref={track} {...handlers} tabIndex={0} aria-label={title} className="track mt-6 flex cursor-grab snap-x gap-4 overflow-x-auto py-3 select-none focus-visible:-outline-offset-4">
        {cards.map((c, i) => {
          const body = (
            <>
              <span className="flex items-start justify-between gap-4">
                <span className={cn("grid size-14 place-items-center rounded-[18px]", i % 3 === 0 ? "bg-green text-paper" : i % 3 === 1 ? "bg-green-wash text-green" : "bg-amber-wash text-amber")}><Icon name={c.icon ?? "check"} className="size-7" /></span>
                {c.tag && <span className="rounded-full bg-amber-wash px-3 py-1 text-[14px] font-medium text-amber">{c.tag}</span>}
                {c.href && <Icon name="arrow" className="mt-3 size-6 text-ink-3 transition-transform duration-500 ease-out-expo group-hover:translate-x-1" />}
              </span>
              <span className="block"><span className="block text-[clamp(1.35rem,1.8vw,1.6rem)] leading-[1.14] font-semibold tracking-[-0.026em] text-balance">{c.t}</span><span className="mt-3 block text-[16px] leading-[1.5] text-ink-2">{c.d}</span></span>
            </>
          );
          return <li key={c.t} className="w-[82%] max-w-[330px] shrink-0 snap-start">{c.href ? <Link href={c.href} draggable={false} className={look}>{body}</Link> : <div className={look}>{body}</div>}</li>;
        })}
      </ol>
    </section>
  );
}
