"use client";

import { useState } from "react";
import { Amount } from "@/components/motion/Amount";
import { Row, Tag, TotalBar } from "@/components/ui/Panel";
import { cn } from "@/lib/cn";

const PTR = 7200;
const LIMIT = 6_000_000;
const USED = 4_230_000;

export function SchemeDemo() {
  const [qty, setQty] = useState(60);
  const free = Math.floor(qty / 10);
  const order = qty * PTR;
  const after = USED + order;
  const over = after > LIMIT;
  return (
    <div className="grid gap-6 rounded-panel bg-soft p-4 sm:p-7 md:grid-cols-2 md:gap-10">
      <div>
        <label className="block rounded-card bg-paper p-5">
          <span className="flex items-baseline justify-between"><span className="text-[17px] font-medium">Strips ordered</span><span className="num text-[34px] leading-none font-semibold tracking-[-0.03em]">{qty}</span></span>
          <input type="range" className="slider mt-3" min={10} max={400} step={5} value={qty} onChange={(e) => setQty(Number(e.target.value))} />
          <span className="text-[14px] text-ink-3">Telmisartan 40 at ₹72.00 a strip, scheme 10 + 1</span>
        </label>
        <div className="mt-3 rounded-card bg-paper p-5">
          <p className="flex justify-between text-[16px]"><span className="font-medium">Credit limit</span><span className="num text-ink-3">₹60,000</span></p>
          <div className="mt-3 flex h-4 overflow-hidden rounded-full bg-soft-2">
            <span className="bg-green" style={{ width: `${(USED / LIMIT) * 100}%` }} />
            <span className={cn("transition-[width,background-color] duration-300 ease-out-expo", over ? "bg-red" : "bg-mint-2")} style={{ width: `${Math.min(100 - (USED / LIMIT) * 100, (order / LIMIT) * 100)}%` }} />
          </div>
          <p className="mt-3 flex flex-wrap justify-between gap-x-4 text-[14px] text-ink-3"><span>Already owed ₹42,300</span><span>This order <Amount paise={order} decimals={false} /></span></p>
        </div>
      </div>
      <div aria-live="polite">
        <Row a="Free strips" note="Added to the order at no charge" b={free} />
        <Row a="Strips to dispatch" b={qty + free} />
        <Row a="Real cost per strip" note="For the retailer, before GST" b={<Amount paise={Math.round(order / (qty + free))} />} />
        <Row a="Credit check" b={<Tag tone={over ? "red" : "green"}>{over ? "Needs approval" : "Within limit"}</Tag>} />
        <TotalBar a="Order, before GST" b={<Amount paise={order} />} />
      </div>
    </div>
  );
}
