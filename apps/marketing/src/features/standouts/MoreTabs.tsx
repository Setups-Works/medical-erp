"use client";

import { motion } from "motion/react";
import { useState } from "react";
import { Segmented } from "@/components/ui/Segmented";
import { groups } from "@/content/standouts";
import { cn } from "@/lib/cn";

/** The smaller features, one group of people at a time. */
export function MoreTabs() {
  const [who, setWho] = useState(groups[0]!.title);
  const items = groups.find((g) => g.title === who)!.items;
  return (
    <>
      <Segmented label="Who it helps" value={who} onChange={setWho} options={groups.map((g) => ({ value: g.title, label: g.title }))} />
      <ul aria-live="polite" className={cn("mt-6 grid gap-4 sm:grid-cols-2 lg:min-h-[496px] lg:content-start", items.length > 4 ? "lg:grid-cols-3" : "lg:grid-cols-2")}>
        {items.map((x, i) => (
          <motion.li key={x.t} initial={{ opacity: 0, y: 22 }} animate={{ opacity: 1, y: 0 }} transition={{ delay: i * 0.05, duration: 0.5, ease: [0.16, 1, 0.3, 1] }} className={cn("flex min-h-[200px] flex-col justify-between gap-6 rounded-panel p-7 lg:min-h-[240px]", i === 0 ? "bg-green text-paper" : "bg-paper")}>
            <h3 className="max-w-[20ch] text-[clamp(1.45rem,2.1vw,1.85rem)] leading-[1.1] tracking-[-0.032em]">{x.t}</h3><p className={cn("max-w-[50ch] text-[16px]", i === 0 ? "text-mint" : "text-ink-2")}>{x.d}</p>
          </motion.li>
        ))}
      </ul>
    </>
  );
}
