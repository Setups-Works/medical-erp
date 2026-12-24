"use client";

import { MotionConfig, motion } from "motion/react";
import { useState } from "react";
import { Button } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { cn } from "@/lib/cn";

const limits = [
  { t: "Only these jobs", v: "stock.read, orders.write", d: "Anything else is refused, whoever is asking." },
  { t: "Only this address", v: "203.0.113.24", d: "Optional. The key is useless from anywhere else." },
  { t: "Only this fast", v: "60 calls a minute", d: "You choose, up to 600." },
  { t: "Only until", v: "31 Mar 2027", d: "Renew it and the old secret works for one more day." },
];

/** One key with its limits, and the switch that ends it. */
export function KeyCard() {
  const [live, setLive] = useState(true);
  return (
    <MotionConfig reducedMotion="user">
      <div className="grid grid-cols-[minmax(0,1fr)] gap-4 lg:grid-cols-[minmax(0,5fr)_minmax(0,7fr)]">
        <div className={cn("relative flex min-h-[340px] flex-col justify-between overflow-hidden rounded-panel p-7 transition-colors duration-700 sm:p-9", live ? "bg-green text-paper" : "bg-soft-2 text-ink-2")}>
          <div className="relative flex items-start justify-between gap-4"><div><p className="text-[clamp(1.6rem,2.5vw,2.1rem)] leading-tight font-semibold tracking-[-0.034em]">Web shop</p><p className={live ? "text-mint" : ""} aria-live="polite">{live ? "Working" : "Revoked. Every call is refused."}</p></div><Button variant={live ? "mint" : "primary"} onClick={() => setLive(!live)}>{live ? "Revoke" : "Make a new one"}</Button></div>
          <motion.span aria-hidden animate={live ? { rotate: 0, x: 0, y: 0 } : { rotate: 38, x: 30, y: 40 }} transition={{ type: "spring", duration: 0.9, bounce: 0.3 }} className="absolute -right-6 -bottom-12 opacity-20"><Icon name="key" className="size-64" /></motion.span>
          <p translate="no" className="relative font-mono text-[15px]">client_id&nbsp; web-shop-7f3c…<br />secret&nbsp;&nbsp;&nbsp;&nbsp; {live ? "shown once" : "no longer valid"}</p>
        </div>
        <dl className="grid gap-3 sm:grid-cols-2">{limits.map((l) => <div key={l.t} className={cn("flex min-h-[164px] flex-col justify-between gap-4 rounded-card bg-soft p-6 transition-opacity duration-500", !live && "opacity-45")}><dt className="text-ink-2">{l.t}</dt><dd><span className="block text-[20px] leading-tight font-semibold tracking-[-0.02em] [overflow-wrap:anywhere]">{l.v}</span><span className="mt-1.5 block text-[15px] text-ink-2">{l.d}</span></dd></div>)}</dl>
      </div>
    </MotionConfig>
  );
}
