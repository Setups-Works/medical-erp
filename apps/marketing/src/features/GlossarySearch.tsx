"use client";

import { useState } from "react";
import { Icon } from "@/components/ui/Icon";
import { glossary } from "@/content/glossary";
import { cn } from "@/lib/cn";

/** Terms as cards, by first letter, narrowed by the search box. */
export function GlossarySearch() {
  const [query, setQuery] = useState("");
  const q = query.trim().toLowerCase();
  const shown = glossary.filter((g) => !q || `${g.t} ${g.d}`.toLowerCase().includes(q));
  const letters = [...new Set(shown.map((g) => g.t[0]!.toUpperCase()))];
  return (
    <>
      <div className="sticky top-[76px] z-20 bg-paper py-3">
        <label className="flex h-[68px] items-center gap-4 rounded-full bg-soft px-7 text-[clamp(1.1rem,1.7vw,1.4rem)] focus-within:shadow-[inset_0_0_0_2px_var(--color-green)]">
          <Icon name="search" className="size-6 shrink-0 text-green" /><span className="sr-only">Search terms</span>
          <input value={query} onChange={(e) => setQuery(e.target.value)} placeholder="Search, for example “PTR”" className="h-full min-w-0 flex-1 bg-transparent outline-none placeholder:text-ink-3" />
          <span aria-live="polite" className="num shrink-0 text-[15px] text-ink-3">{shown.length}<span className="sr-only"> terms</span></span>
        </label>
        <p className="mt-3 flex gap-1 overflow-x-auto [scrollbar-width:none]">{letters.map((l) => <a key={l} href={`#letter-${l}`} className="grid size-10 shrink-0 place-items-center rounded-full font-medium text-ink-2 hover:bg-green hover:text-paper">{l}</a>)}</p>
      </div>
      <div className="mt-4 grid gap-3">
        {letters.map((l, n) => (
          <section key={l} id={`letter-${l}`} aria-label={l} className="grid scroll-mt-60 gap-3 md:grid-cols-[120px_minmax(0,1fr)]">
            <p aria-hidden className={cn("grid place-items-center rounded-card text-[52px] leading-none font-semibold tracking-[-0.05em] max-md:h-20 md:min-h-[150px]", n % 2 ? "bg-green-wash text-green" : "bg-green text-paper")}>{l}</p>
            <dl className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">{shown.filter((g) => g.t[0]!.toUpperCase() === l).map((g) => <div key={g.t} className="rounded-card bg-soft p-6 sm:min-h-[150px]"><dt className="text-[21px] leading-tight font-semibold tracking-[-0.026em]">{g.t}</dt><dd className="mt-2 text-[16px] leading-[1.5] text-ink-2">{g.d}</dd></div>)}</dl>
          </section>
        ))}
      </div>
      {!shown.length && <p className="rounded-panel bg-soft p-10 text-ink-2">No term matches “{query}”.</p>}
    </>
  );
}
