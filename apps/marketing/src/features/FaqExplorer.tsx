"use client";

import Link from "next/link";
import { useState } from "react";
import { Accordion } from "@/components/ui/Accordion";
import { Icon } from "@/components/ui/Icon";
import { faqs } from "@/content/faq";

/** Every question by subject, narrowed by the search box. */
export function FaqExplorer() {
  const [query, setQuery] = useState("");
  const q = query.trim().toLowerCase();
  const shown = faqs.map((g) => ({ ...g, items: g.items.filter((x) => !q || `${x.q} ${x.a}`.toLowerCase().includes(q)) })).filter((g) => g.items.length);
  return (
    <>
      <label className="flex h-[72px] items-center gap-4 rounded-full bg-soft px-7 text-[clamp(1.1rem,1.7vw,1.4rem)] focus-within:shadow-[inset_0_0_0_2px_var(--color-green)]">
        <Icon name="search" className="size-6 shrink-0 text-green" /><span className="sr-only">Search the questions</span>
        <input value={query} onChange={(e) => setQuery(e.target.value)} placeholder="Try “internet” or “GST”" className="h-full min-w-0 flex-1 bg-transparent outline-none placeholder:text-ink-3" />
      </label>
      <div className="mt-10 grid gap-10 lg:grid-cols-[230px_minmax(0,1fr)] lg:gap-[5vw]">
        <nav aria-label="Subjects" className="flex flex-wrap gap-2 lg:sticky lg:top-28 lg:flex-col lg:self-start">
          {shown.map((g) => <a key={g.group} href={`#${slug(g.group)}`} className="rounded-full bg-soft px-5 py-2.5 font-medium transition-colors hover:bg-green hover:text-paper lg:self-start">{g.group}</a>)}
        </nav>
        <div aria-live="polite" className="grid gap-4">
          {shown.map((g) => <section key={g.group} id={slug(g.group)} className="rounded-panel bg-soft px-6 pt-8 pb-4 sm:px-10"><h2 className="mb-5 text-[clamp(1.5rem,2.5vw,2.1rem)] leading-tight tracking-[-0.034em]">{g.group}</h2><Accordion key={q} items={g.items} /></section>)}
          {!shown.length && <p className="rounded-panel bg-soft p-10 text-ink-2">Nothing about “{query}” yet. <Link href="/contact/" className="font-medium text-green underline underline-offset-4">Ask us</Link>.</p>}
        </div>
      </div>
    </>
  );
}
const slug = (s: string) => s.toLowerCase().replace(/[^a-z]+/g, "-");
