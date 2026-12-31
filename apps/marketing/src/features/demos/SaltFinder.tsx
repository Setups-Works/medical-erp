"use client";

import { AnimatePresence, motion } from "motion/react";
import { useState } from "react";
import { Row, Tag } from "@/components/ui/Panel";
import { cn } from "@/lib/cn";

/* Brand names are made up; only the salts are real. */
const SALTS = [
  { salt: "Cetirizine 10 mg", out: "Zerinova 10", alts: [["Cetavion", "42 strips", "03/28", "₹38.00"], ["Norhista", "18 strips", "11/27", "₹34.50"], ["Allerquin", "7 strips", "06/28", "₹41.00"]] },
  { salt: "Pantoprazole 40 mg", out: "Pantoveda 40", alts: [["Gastrilon", "26 strips", "01/28", "₹96.00"], ["Pepzorin", "12 strips", "09/27", "₹88.50"]] },
  { salt: "Telmisartan 40 mg", out: "Telmivora 40", alts: [["Tensaril", "31 strips", "05/28", "₹72.00"], ["Cardivane", "15 strips", "02/28", "₹69.00"], ["Pressolin", "4 strips", "12/27", "₹75.50"]] },
] as const;

export function SaltFinder() {
  const [i, setI] = useState(0);
  const s = SALTS[i]!;
  return (
    <div className="grid gap-4 rounded-panel bg-soft p-4 sm:p-7 md:grid-cols-2 md:gap-8">
      <div role="group" aria-label="Medicine that has run out" className="grid content-start gap-2">
        {SALTS.map((x, j) => (
          <button key={x.out} type="button" aria-pressed={i === j} onClick={() => setI(j)}
            className={cn("flex items-center justify-between gap-3 rounded-row px-4 py-4 text-left transition-colors", i === j ? "bg-green text-paper" : "bg-paper hover:bg-green-wash")}>
            <span><span className="block text-[17px] font-medium">{x.out}</span><span className={cn("text-[14px]", i === j ? "text-mint" : "text-ink-3")}>{x.salt}</span></span>
            <Tag tone="red">Out of stock</Tag>
          </button>
        ))}
      </div>
      <div className="min-h-[270px]" aria-live="polite">
        <p className="px-1 text-[16px] font-medium">Also {s.salt}</p>
        <AnimatePresence mode="popLayout" initial={false}>
          {s.alts.map(([name, stock, exp, price], j) => (
            <motion.div key={name} initial={{ opacity: 0, x: 40 }} animate={{ opacity: 1, x: 0 }} exit={{ opacity: 0, x: -20 }} transition={{ delay: j * 0.06, duration: 0.4, ease: [0.16, 1, 0.3, 1] }}>
              <Row a={name} note={`${stock}, exp ${exp}`} b={price} />
            </motion.div>
          ))}
        </AnimatePresence>
      </div>
    </div>
  );
}
