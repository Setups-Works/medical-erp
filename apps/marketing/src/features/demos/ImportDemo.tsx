"use client";

import { motion } from "motion/react";
import { useState } from "react";
import { Button } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { Tag } from "@/components/ui/Panel";
import { cn } from "@/lib/cn";

const LINES = [
  { code: "PCM650-10S", raw: "PARACETAMOL TAB 650", item: "Paracetamol 650", batch: "PX204", exp: "08/28", qty: "100 + 10 free" },
  { code: "CFX200-10S", raw: "CEFIXIME 200MG TAB", item: "Cefixime 200", batch: "CF2304", exp: "09/27", qty: "40 + 4 free" },
  { code: "ORS-SCH-21", raw: "ORS SACHET 21G", item: "ORS sachet", batch: "OR077", exp: "11/27", qty: "200" },
  { code: "CTZ10-10S", raw: "CETIRIZINE TAB 10", item: "Cetirizine 10", batch: "CT118", exp: "03/28", qty: "60 + 6 free" },
];
const NEXT = ["Match the items", "Post the purchase", "Start again"];
const SAYS = ["A supplier file with four lines, in the supplier’s own names.", "Matched to your items. These codes will be recognised next time.", "Posted. Four batches in stock, and the supplier’s account updated."];

export function ImportDemo() {
  const [step, setStep] = useState(0);
  return (
    <div className="rounded-panel bg-soft p-4 sm:p-7">
      <div className="mb-5 flex flex-wrap items-center justify-between gap-4">
        <p aria-live="polite" className="max-w-[44ch] text-[17px] font-medium">{SAYS[step]}</p>
        <Button onClick={() => setStep((s) => (s + 1) % 3)}>{NEXT[step]}</Button>
      </div>
      <ul className="grid gap-2">
        {LINES.map((l, i) => (
          <li key={l.code} className="grid items-center gap-x-4 gap-y-1 rounded-row bg-paper px-4 py-3.5 md:grid-cols-[1.1fr_40px_1.4fr_auto]">
            <span className="min-w-0"><span className="block font-mono text-[14px]">{l.raw}</span><span className="font-mono text-[13px] text-ink-3">{l.code}</span></span>
            <motion.span aria-hidden className="hidden text-green md:block" animate={{ opacity: step ? 1 : 0.15, x: step ? 0 : -10 }} transition={{ delay: step ? i * 0.12 : 0 }}><Icon name="arrow" /></motion.span>
            <motion.span className={cn("min-w-0", !step && "invisible max-md:hidden")} initial={false} animate={{ opacity: step ? 1 : 0, x: step ? 0 : -24 }} transition={{ delay: step ? 0.08 + i * 0.12 : 0, duration: 0.45, ease: [0.16, 1, 0.3, 1] }}>
              <span className="block text-[16px] font-medium">{l.item}</span><span className="text-[14px] text-ink-3">Batch {l.batch}, exp {l.exp}, {l.qty}</span>
            </motion.span>
            <span><Tag tone={step === 2 ? "green" : step ? "plain" : "amber"}>{["Not matched", "Matched", "In stock"][step]}</Tag></span>
          </li>
        ))}
      </ul>
    </div>
  );
}
