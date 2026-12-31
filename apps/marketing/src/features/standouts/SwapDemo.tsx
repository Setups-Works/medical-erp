"use client";

import { useState } from "react";
import { Amount } from "@/components/motion/Amount";
import { Button } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { Tag, TotalBar } from "@/components/ui/Panel";
import { cn } from "@/lib/cn";
import { rupees } from "@/lib/money";

/* Brand names are made up; only the salts are real. Prescription medicines stay as prescribed, the product's default. */
const LINES = [
  { name: "Telmivora 40", salt: "Telmisartan 40 mg", price: 14200, to: "Tensaril 40", toPrice: 7200 },
  { name: "Pantoveda 40", salt: "Pantoprazole 40 mg", price: 16800, to: "Gastrilon 40", toPrice: 9600 },
  { name: "Zerinova 10", salt: "Cetirizine 10 mg", price: 5800, to: "Norhista 10", toPrice: 3450 },
  { name: "Cefimora 200", salt: "Cefixime 200 mg", price: 10920 },
] as const;
const TOTAL = LINES.reduce((sum, l) => sum + l.price, 0);

/** Every cheaper equivalent on the bill at once; each swap is ticked by a person. */
export function SwapDemo() {
  const [on, setOn] = useState<string[]>([]);
  const saved = LINES.reduce((sum, l) => sum + ("to" in l && on.includes(l.name) ? l.price - l.toPrice : 0), 0);
  const all = LINES.filter((l) => "to" in l).map((l) => l.name);
  const everything = on.length === all.length;
  return (
    <div className="rounded-panel bg-soft p-4 sm:p-7">
      <ul className="grid gap-2">
        {LINES.map((l) => {
          const ticked = on.includes(l.name);
          if (!("to" in l)) return (
            <li key={l.name} className="flex items-center gap-4 rounded-row bg-paper px-4 py-3.5">
              <Icon name="lock" className="size-6 shrink-0 text-ink-3" />
              <span className="min-w-0 grow"><span className="block font-medium">{l.name}</span><span className="block text-[14px] text-ink-3">{l.salt}</span></span>
              <span className="text-right"><span className="num block font-medium">{rupees(l.price)}</span><span className="block text-[14px] text-ink-3">Sold as prescribed</span></span>
            </li>
          );
          return (
            <li key={l.name}>
              <button type="button" role="checkbox" aria-checked={ticked} onClick={() => setOn((v) => (ticked ? v.filter((n) => n !== l.name) : [...v, l.name]))} className="flex w-full items-center gap-4 rounded-row bg-paper px-4 py-3.5 text-left hover:bg-green-wash">
                <span aria-hidden className={cn("grid size-6 shrink-0 place-items-center rounded-[7px] transition-colors", ticked ? "bg-green text-paper" : "shadow-[inset_0_0_0_2px_var(--color-ink-3)]")}>{ticked && <Icon name="check" className="size-4" />}</span>
                <span className="min-w-0 grow"><span className="block font-medium">{ticked ? l.to : l.name}</span><span className="block text-[14px] text-ink-3">{ticked ? `Instead of ${l.name}` : `${l.salt}. Also ${l.to}`}</span></span>
                <span className="shrink-0 text-right"><span className="block font-medium"><Amount paise={ticked ? l.toPrice : l.price} /></span><Tag tone={ticked ? "green" : "plain"}>{ticked ? "Saves" : "Could save"} {rupees(l.price - l.toPrice)}</Tag></span>
              </button>
            </li>
          );
        })}
      </ul>
      <TotalBar a={saved ? `Saves the customer ${rupees(saved)}` : "Bill total"} b={<Amount paise={TOTAL - saved} />} tone={saved ? "green" : "ink"} />
      <Button variant="outline" className="mt-4 bg-paper" onClick={() => setOn(everything ? [] : all)}>{everything ? "Put the originals back" : "Tick all three"}</Button>
    </div>
  );
}
