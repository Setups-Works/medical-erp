"use client";

import { useState } from "react";
import { SplitHeading } from "@/components/motion/SplitHeading";
import { useTrack } from "@/components/motion/useTrack";
import { ButtonLink } from "@/components/ui/Button";
import { Note } from "@/components/ui/Note";
import { Icon } from "@/components/ui/Icon";
import { Segmented } from "@/components/ui/Segmented";
import { Sheet } from "@/components/ui/Sheet";
import { type Module, modules } from "@/content/modules";
import { ArtStage } from "@/features/home/ArtStage";

const KINDS = [{ value: "Retail", label: "A medical shop" }, { value: "Wholesale", label: "A distributor" }, { value: "Both", label: "Both" }] as const;
type Kind = (typeof KINDS)[number]["value"];
const says: Record<Kind, string> = {
  Retail: "The retail edition: counter billing, prescriptions, refills and the offline counter app.",
  Wholesale: "The wholesale edition: orders, schemes, credit limits, dispatch and collections.",
  Both: "Both editions on the same medicines, stock and books.",
};
const arrow = "grid size-12 place-items-center rounded-full bg-soft-2 transition-[background-color,opacity] hover:bg-line disabled:pointer-events-none disabled:opacity-40";

/** Say what you run, then slide through the parts you would get. A card opens a summary that links to its page. */
export function EditionPicker() {
  const [kind, setKind] = useState<Kind>("Retail");
  const [shown, setShown] = useState<Module | null>(null);
  const mine = modules.filter((m) => kind === "Both" || m.edition === "Both" || m.edition === kind);
  const not = modules.filter((m) => !mine.includes(m));
  return (
    <section id="editions" className="bg-soft py-14 md:py-20">
      <div className="wrap flex flex-col justify-between gap-5 lg:flex-row lg:items-end">
        <div className="flex flex-wrap items-center gap-x-6 gap-y-4"><SplitHeading className="h-section">I run</SplitHeading><Segmented label="What you run" value={kind} onChange={setKind} options={KINDS} /></div>
        <p aria-live="polite" className="max-w-[46ch] text-[17px] text-ink-2"><strong className="num font-semibold text-ink">{mine.length} of {modules.length} parts.</strong> {says[kind]}{not.length > 0 && ` Not in it: ${not.map((m) => m.name.toLowerCase()).join(", ")}.`}</p>
      </div>
      <Parts key={kind} items={mine} onOpen={setShown} />
      <div className="wrap"><Note of="price" /></div>
      <Sheet open={shown !== null} onClose={() => setShown(null)} title={shown?.name ?? ""} className="max-w-[1080px]">
        {shown && (
          <>
            <div className="grid gap-6 rounded-panel bg-soft p-5 sm:p-8 md:grid-cols-2 md:gap-10">
              <p className="self-center text-[clamp(1.25rem,2.1vw,1.7rem)] leading-[1.28] font-medium tracking-[-0.022em] text-ink-3"><strong className="font-semibold text-ink">{shown.headline}.</strong> {shown.lead}</p>
              <div className="rounded-card bg-green-wash p-4"><ArtStage slug={shown.slug} /></div>
            </div>
            <ul className="mt-7 grid gap-x-8 gap-y-4 md:grid-cols-3">{shown.features.filter((f) => !f.planned).slice(0, 6).map((f) => <li key={f.t} className="flex gap-3"><Icon name="check" className="mt-1 size-5 shrink-0 text-green" />{f.t}</li>)}</ul>
            <ButtonLink href={`/features/${shown.slug}/`} className="mt-8 max-sm:w-full">Everything in {shown.name === "GST" ? shown.name : shown.name.toLowerCase()}<Icon name="arrow" /></ButtonLink>
          </>
        )}
      </Sheet>
    </section>
  );
}

function Parts({ items, onOpen }: { items: Module[]; onOpen: (m: Module) => void }) {
  const { track, active, atEnd, go, handlers } = useTrack(items.length);
  return (
    <>
      <ol ref={track} {...handlers} aria-label="Parts in this edition" className="track mt-5 flex cursor-grab snap-x gap-4 overflow-x-auto py-3 select-none md:gap-5">
        {items.map((m) => (
          <li key={m.slug} className="w-[84%] max-w-[372px] shrink-0 snap-start">
            <button type="button" aria-haspopup="dialog" onClick={() => onOpen(m)} className="group flex h-full min-h-[clamp(430px,calc(100svh-350px),500px)] w-full flex-col rounded-panel bg-paper p-7 text-left transition-transform duration-500 ease-out-expo hover:scale-[1.015] sm:p-8">
              <span className="text-[clamp(1.5rem,2vw,1.75rem)] leading-[1.14] font-semibold tracking-[-0.028em]">{m.name}</span>
              <span className="mt-2 text-ink-2">{m.note}</span>
              <span className="mt-5 mb-5 grid w-full grow place-items-center rounded-card bg-green-wash p-3"><ArtStage slug={m.slug} /></span>
              <span className="-mr-2 -mb-2 grid size-11 place-items-center self-end rounded-full bg-ink text-paper transition-colors group-hover:bg-green"><Icon name="plus" className="size-6" /></span>
            </button>
          </li>
        ))}
      </ol>
      <div className="wrap mt-3 flex justify-end gap-3">
        <button type="button" aria-label="Previous" disabled={active === 0} onClick={() => go(active - 1)} className={arrow}><Icon name="chevron" className="size-6 rotate-90" /></button>
        <button type="button" aria-label="Next" disabled={atEnd} onClick={() => go(active + 1)} className={arrow}><Icon name="chevron" className="size-6 -rotate-90" /></button>
      </div>
    </>
  );
}
