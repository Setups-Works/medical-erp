"use client";

import { useState } from "react";
import { Amount } from "@/components/motion/Amount";
import { Segmented } from "@/components/ui/Segmented";
import { cn } from "@/lib/cn";
import { gstInside } from "@/lib/money";

/* Sample rates for the picture only; the product reads its rates from dated settings. */
const RATES = [{ value: "0", label: "Nil" }, { value: "5", label: "5%" }, { value: "18", label: "18%" }] as const;
const PLACES = [{ value: "same", label: "Same state" }, { value: "other", label: "Another state" }] as const;

export function GstSplit() {
  const [price, setPrice] = useState(1050);
  const [rate, setRate] = useState<(typeof RATES)[number]["value"]>("5");
  const [place, setPlace] = useState<(typeof PLACES)[number]["value"]>("same");
  const total = price * 100;
  const tax = gstInside(total, Number(rate));
  const cgst = Math.ceil(tax / 2);
  const parts = place === "same"
    ? [{ t: "Medicine", v: total - tax, c: "bg-green text-paper" }, { t: "CGST", v: cgst, c: "bg-mint" }, { t: "SGST", v: tax - cgst, c: "bg-mint-2" }]
    : [{ t: "Medicine", v: total - tax, c: "bg-green text-paper" }, { t: "IGST", v: tax, c: "bg-mint" }];
  return (
    <div className="rounded-panel bg-soft p-4 sm:p-7">
      <div className="grid items-end gap-6 md:grid-cols-[1fr_auto_auto]">
        <label className="block">
          <span className="flex justify-between text-[16px] font-medium"><span>Price including GST</span><Amount paise={total} /></span>
          <input type="range" className="slider" min={50} max={5000} step={50} value={price} onChange={(e) => setPrice(Number(e.target.value))} />
        </label>
        <Segmented label="GST rate" options={RATES} value={rate} onChange={setRate} />
        <Segmented label="Customer’s state" options={PLACES} value={place} onChange={setPlace} />
      </div>
      <div className="mt-7 flex min-h-[190px] flex-col gap-2 md:flex-row" aria-live="polite">
        {parts.map((p, i) => (
          <div key={p.t} className={cn("flex min-w-0 flex-col justify-between gap-6 rounded-card p-5 transition-[flex-grow] duration-500 ease-out-expo", p.c)}
            style={{ flex: `${i === 0 ? 100 - Number(rate) : place === "same" ? 18 + Number(rate) / 2 : 30 + Number(rate)} 1 0%` }}>
            <span className="text-[16px]">{p.t}</span>
            <span className="text-[clamp(1.3rem,2.2vw,2rem)] font-semibold tracking-[-0.03em]"><Amount paise={p.v} /></span>
          </div>
        ))}
      </div>
      <p className="mt-4 text-[14px] text-ink-3">Widths are for reading, not to scale. The parts always add up to the price.</p>
    </div>
  );
}
