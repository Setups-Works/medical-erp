"use client";

import { useState } from "react";
import { cn } from "@/lib/cn";

const DAYS = 60;

export function RefillDemo() {
  const [sold, setSold] = useState(60);
  const [daily, setDaily] = useState(2);
  const last = Math.floor(sold / daily);
  const remind = Math.max(1, last - 3);
  return (
    <div className="rounded-panel bg-soft p-4 sm:p-7">
      <div className="grid gap-6 md:grid-cols-2 md:gap-12">
        <label className="block"><span className="flex justify-between text-[16px] font-medium"><span>Tablets sold</span><span className="num">{sold}</span></span>
          <input type="range" className="slider" min={10} max={60} step={5} value={sold} onChange={(e) => setSold(Number(e.target.value))} /></label>
        <label className="block"><span className="flex justify-between text-[16px] font-medium"><span>Taken each day</span><span className="num">{daily}</span></span>
          <input type="range" className="slider" min={1} max={4} value={daily} onChange={(e) => setDaily(Number(e.target.value))} /></label>
      </div>
      <div aria-hidden className="mt-7 grid grid-cols-10 gap-1.5 sm:grid-cols-15 lg:grid-cols-20 lg:gap-2">
        {Array.from({ length: DAYS }, (_, i) => i + 1).map((d) => (
          <span key={d} style={{ transitionDelay: `${(d % 20) * 9}ms` }}
            className={cn("num grid aspect-square place-items-center rounded-full text-[13px] font-medium transition-colors duration-300",
              d === remind ? "bg-ink text-paper" : d <= last ? "bg-green text-mint" : "bg-soft-2 text-ink-3")}>{d}</span>
        ))}
      </div>
      <p aria-live="polite" className="mt-6 text-[clamp(1.25rem,2vw,1.6rem)] leading-snug font-semibold tracking-[-0.025em]">Reminder on day {remind}. The last tablet is on day {last}.</p>
    </div>
  );
}
