"use client";

import Link from "next/link";
import { useState } from "react";
import { Icon } from "@/components/ui/Icon";
import { Segmented } from "@/components/ui/Segmented";
import { modules } from "@/content/modules";
import { ModuleIcon } from "@/features/home/ModuleArt";
import { FeatureList } from "./FeatureList";

const EDITIONS = [{ value: "all", label: "Everything" }, { value: "Retail", label: "Retail" }, { value: "Wholesale", label: "Wholesale" }] as const;
type Choice = (typeof EDITIONS)[number]["value"];

/** Every feature of every module, with a search and an edition filter. */
export function FeatureExplorer() {
  const [query, setQuery] = useState("");
  const [edition, setEdition] = useState<Choice>("all");
  const q = query.trim().toLowerCase();
  const shown = modules
    .filter((m) => edition === "all" || m.edition === "Both" || m.edition === edition)
    .map((m) => ({ ...m, features: m.features.filter((f) => !q || `${m.name} ${f.t} ${f.d}`.toLowerCase().includes(q)) }))
    .filter((m) => m.features.length);
  const count = shown.reduce((n, m) => n + m.features.length, 0);
  return (
    <>
      <div className="sticky top-[76px] z-20 bg-paper py-3">
        <div className="wrap flex flex-wrap items-center gap-3">
          <label className="flex h-12 min-w-[min(100%,260px)] flex-1 items-center gap-3 rounded-full bg-soft px-5 focus-within:shadow-[inset_0_0_0_2px_var(--color-green)]">
            <Icon name="search" className="size-5 text-ink-3" /><span className="sr-only">Search features</span>
            <input value={query} onChange={(e) => setQuery(e.target.value)} placeholder="Search, for example “expiry”" className="h-full min-w-0 flex-1 bg-transparent outline-none placeholder:text-ink-3" />
          </label>
          <Segmented label="Edition" options={EDITIONS} value={edition} onChange={setEdition} />
          <p aria-live="polite" className="num text-[15px] text-ink-3 max-sm:hidden">{count} {count === 1 ? "feature" : "features"}</p>
        </div>
      </div>
      <div className="wrap">
        {shown.map((m) => (
          <section key={m.slug} id={m.slug} className="mb-4 grid gap-6 rounded-panel bg-soft p-5 sm:p-8 lg:grid-cols-[minmax(0,1fr)_minmax(0,2.6fr)] lg:gap-10">
            <div className="max-lg:px-1 lg:sticky lg:top-40 lg:self-start">
              <ModuleIcon slug={m.slug} className="mb-5 bg-green text-paper" />
              <h2 className="text-[clamp(1.6rem,2.5vw,2.15rem)] leading-tight tracking-[-0.034em]">{m.name}</h2>
              <p className="mt-1.5 max-w-[30ch] text-[16px] text-ink-3">{m.note}</p>
              <Link href={`/features/${m.slug}/`} className="mt-4 inline-flex items-center gap-2 font-medium text-green">See it working <Icon name="arrow" className="size-4" /></Link>
            </div>
            <FeatureList features={m.features} />
          </section>
        ))}
        {!shown.length && (
          <div className="py-24 text-center"><p className="h-card">No feature matches “{query}”</p><p className="mt-2 text-ink-2">Try a shorter word, or <Link href="/contact/" className="font-medium text-green underline underline-offset-4">ask us about it</Link>.</p></div>
        )}
      </div>
    </>
  );
}
