"use client";

import { AnimatePresence, MotionConfig, motion } from "motion/react";
import Link from "next/link";
import { useState } from "react";
import { Icon } from "@/components/ui/Icon";
import { Tag } from "@/components/ui/Panel";
import { Segmented } from "@/components/ui/Segmented";
import { integrations } from "@/content/integrations";
import { cn } from "@/lib/cn";

const GROUPS = ["Everything", "Counter", "Messages", "Tax and books", "Your systems"] as const;

/** What it connects to, as tiles that rearrange when a group is chosen. */
export function IntegrationBoard() {
  const [group, setGroup] = useState<(typeof GROUPS)[number]>("Everything");
  const shown = integrations.filter((i) => group === "Everything" || i.group === group);
  return (
    <MotionConfig reducedMotion="user">
      <Segmented label="Kind of connection" value={group} onChange={setGroup} options={GROUPS.map((g) => ({ value: g, label: g }))} />
      <ul aria-live="polite" className="mt-6 grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
        <AnimatePresence mode="popLayout" initial={false}>
          {shown.map((i, at) => {
            const built = i.status === "Built";
            const body = (
              <>
                <span className="flex items-start justify-between gap-4"><span className={cn("grid size-14 place-items-center rounded-[18px]", built ? "bg-green text-paper" : "bg-paper text-ink-3")}><Icon name={i.icon} className="size-7" /></span><Tag tone={built ? "green" : "amber"}>{i.status}</Tag></span>
                <span><span className="flex items-center gap-2 text-[22px] leading-tight font-semibold tracking-[-0.026em]">{i.t}{i.href && <Icon name="arrow" className="size-5 text-green transition-transform duration-500 ease-out-expo group-hover:translate-x-1" />}</span><span className="mt-1.5 block text-[16px] text-ink-2">{i.d}</span></span>
              </>
            );
            const look = "group flex h-full min-h-[210px] flex-col justify-between gap-6 rounded-panel bg-soft p-6 transition-colors";
            return (
              <motion.li key={i.t} layout className={cn(at === shown.length - 1 && shown.length % 3 === 1 && "lg:col-span-3")} initial={{ opacity: 0, scale: 0.94 }} animate={{ opacity: 1, scale: 1 }} exit={{ opacity: 0, scale: 0.94 }} transition={{ duration: 0.4, ease: [0.16, 1, 0.3, 1] }}>
                {i.href ? <Link href={i.href} className={cn(look, "hover:bg-green-wash")}>{body}</Link> : <div className={look}>{body}</div>}
              </motion.li>
            );
          })}
        </AnimatePresence>
      </ul>
    </MotionConfig>
  );
}
