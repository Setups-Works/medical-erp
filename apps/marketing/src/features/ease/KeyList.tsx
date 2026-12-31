"use client";

import { useState } from "react";
import { Icon } from "@/components/ui/Icon";
import { Kbd } from "@/components/ui/Kbd";
import { keyGroups } from "@/content/keys";

/** Every shortcut, filtered by what it does or by its keys. */
export function KeyList() {
  const [q, setQ] = useState("");
  const want = q.toLowerCase().replace(/\+/g, " ").replace(/\s+/g, " ").trim();
  const shown = keyGroups.map((g) => ({ ...g, keys: g.keys.filter((x) => `${x.t} ${x.k.join(" ")} ${g.name}`.toLowerCase().includes(want)) })).filter((g) => g.keys.length);
  return (
    <>
      <label className="flex h-14 max-w-[520px] items-center gap-3 rounded-full bg-soft px-5 focus-within:outline-2 focus-within:outline-green">
        <Icon name="search" className="size-5 text-ink-3" /><span className="sr-only">Filter the shortcuts</span>
        <input value={q} onChange={(e) => setQ(e.target.value)} placeholder="Stock, or Ctrl K" className="h-full min-w-0 flex-1 bg-transparent outline-none placeholder:text-ink-3" />
      </label>
      <p role="status" className="sr-only">{shown.reduce((n, g) => n + g.keys.length, 0)} shortcuts</p>
      {shown.length === 0 && <p className="mt-10 text-ink-2">No shortcut matches that.</p>}
      {shown.map((g) => (
        <div key={g.name} className="mt-10 grid gap-5 border-t border-line pt-8 lg:grid-cols-[minmax(0,3fr)_minmax(0,9fr)] lg:gap-[4vw]">
          <div><h3 className="h-card">{g.name}</h3><p className="mt-1 text-ink-3">{g.note}</p></div>
          <ul className="grid gap-x-10 sm:grid-cols-2">
            {g.keys.map((x) => <li key={x.t} className="flex min-h-14 items-center justify-between gap-4 border-b border-line py-2"><span>{x.t}</span><Kbd keys={x.k} /></li>)}
          </ul>
        </div>
      ))}
    </>
  );
}
