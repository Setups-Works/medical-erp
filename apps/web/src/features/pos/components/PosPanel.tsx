"use client";

import { Kbd, cn } from "@marunthagam/ui";

/** One block of the bill panel: a small heading with its key, then the content. */
export function PosPanel({ title, hotkey, className, children, ...rest }: { title: string; hotkey?: string; className?: string; children: React.ReactNode; "data-testid"?: string }) {
  return (
    <section aria-label={title} className={cn("flex flex-col gap-1.5 border-b border-line px-4 py-2.5 2xl:px-5", className)} {...rest}>
      <h2 className="flex items-center justify-between text-[12px] font-normal text-ink-3">
        {title}
        {hotkey && <Kbd>{hotkey}</Kbd>}
      </h2>
      {children}
    </section>
  );
}

export const partyButton = "-mx-2 flex h-auto min-h-10 justify-start gap-2.5 px-2 py-1 text-left font-normal whitespace-normal pointer-coarse:h-auto";
export const partyBadge = "grid size-[30px] shrink-0 place-items-center rounded-full bg-sunken text-[11px] font-medium text-ink-2";
