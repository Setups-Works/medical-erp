"use client";

import { useEffect, useState } from "react";
import { SplitHeading } from "@/components/motion/SplitHeading";
import { useTrack } from "@/components/motion/useTrack";
import { ButtonLink } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { cn } from "@/lib/cn";
import { storySteps } from "./storySteps";

const LAST = storySteps.length - 1;

/** One bill followed through the product: wide cards that slide by themselves, or by swipe, mouse drag, dots and the play button. */
export function BillStory() {
  const [playing, setPlaying] = useState(true);
  const [visible, setVisible] = useState(false);
  const pause = () => setPlaying(false);
  const { track, active, go, reduce, handlers } = useTrack(storySteps.length, pause);

  useEffect(() => { if (reduce) setPlaying(false); }, [reduce]);
  useEffect(() => {
    const el = track.current;
    if (!el) return;
    const io = new IntersectionObserver(([e]) => setVisible(!!e?.isIntersecting), { threshold: 0.4 });
    io.observe(el);
    return () => io.disconnect();
  }, [track]);

  const toggle = () => {
    if (!playing && active === LAST) go(0);
    setPlaying(!playing);
  };

  return (
    <section aria-labelledby="story" className="py-14 md:py-20">
      <div className="wrap"><SplitHeading id="story" className="h-section max-w-[18ch] lg:max-w-none">Follow one strip through the whole shop</SplitHeading></div>

      <ol ref={track} {...handlers} className="track mt-6 flex cursor-grab snap-x snap-mandatory gap-3 overflow-x-auto select-none md:gap-5"
        onWheel={(e) => { if (Math.abs(e.deltaX) > Math.abs(e.deltaY)) pause(); }} onTouchMove={pause} onFocus={pause}>
        {storySteps.map((s, i) => (
          <li key={s.title} data-on={i === active} onClick={() => { if (i !== active) go(i); }}
            className={cn("story-card relative flex w-[95%] shrink-0 snap-start flex-col overflow-hidden rounded-panel md:w-full lg:min-h-[clamp(470px,calc(100svh-270px),690px)]", s.dark ? "on-dark text-paper" : "text-ink", s.look)}>
            <div className="flex flex-col justify-between gap-4 p-6 sm:p-9 lg:flex-row lg:items-start lg:px-10 lg:pt-8 lg:pb-5">
              <div>
                <h3 className="text-[clamp(1.8rem,3.4vw,2.9rem)] leading-[1.06] tracking-[-0.036em]">{s.title}</h3>
                <p className={cn("mt-2 max-w-[44ch] text-[clamp(1.05rem,1.5vw,1.25rem)] lg:max-w-none leading-snug", s.dark ? "text-mint" : "text-ink-2")}>{s.text}</p>
              </div>
              <ButtonLink href={s.href} variant={s.dark ? "mint" : "primary"} className="shrink-0 self-start">{s.link}</ButtonLink>
            </div>
            <div className="story-device mx-auto mt-auto flex w-[calc(100%-28px)] max-w-[680px] grow flex-col rounded-t-[34px] bg-ink p-2.5 pb-0 shadow-float sm:w-[calc(100%-72px)] sm:rounded-t-[44px] sm:p-3.5 sm:pb-0">
              <div className="story-screen grow overflow-hidden rounded-t-[25px] bg-soft pb-5 text-ink sm:rounded-t-[31px]">
                <div className="flex items-center justify-between px-6 pt-4 text-[14px] text-ink-3 sm:px-8 sm:pt-5"><span className="font-medium text-ink">Annai Medicals</span><span>Counter 1</span></div>
                {s.card}
              </div>
            </div>
          </li>
        ))}
      </ol>

      <div className="mx-auto mt-4 flex w-fit items-center gap-3">
        <div className="flex h-14 items-center rounded-full bg-soft-2 px-4">
          {storySteps.map((s, i) => (
            <button key={s.title} type="button" aria-label={s.title} aria-current={i === active ? "step" : undefined} onClick={() => go(i)} className="grid h-full min-w-6 place-items-center">
              <span className={cn("block h-2 overflow-hidden rounded-full transition-[width,background-color] duration-500 ease-out-expo", i === active ? "mx-2 w-12 bg-ink/25" : "w-2 bg-ink/45")}>
                {i === active && (
                  <span className={cn("block h-full rounded-full bg-ink", playing && "story-fill")} style={{ animationPlayState: visible ? "running" : "paused" }}
                    onAnimationEnd={() => { if (i === LAST) setPlaying(false); else go(i + 1); }} />
                )}
              </span>
            </button>
          ))}
        </div>
        <button type="button" onClick={toggle} aria-label={playing ? "Pause" : active === LAST ? "Play again" : "Play"} className="grid size-14 place-items-center rounded-full bg-soft-2 transition-colors hover:bg-line">
          <Icon name={playing ? "pause" : "play"} className="size-6 fill-current" />
        </button>
      </div>
    </section>
  );
}
