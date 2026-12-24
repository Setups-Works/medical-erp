"use client";

import { AnimatePresence, motion } from "motion/react";
import { useState } from "react";
import { Button } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { Panel, Row, TotalBar } from "@/components/ui/Panel";
import { Segmented } from "@/components/ui/Segmented";
import { cn } from "@/lib/cn";
import { QR_PATH, QR_SIZE } from "./sampleQr";

/** Scan the QR of a printed bill: genuine, or cancelled since. */
export function VerifyDemo() {
  const [kind, setKind] = useState<"good" | "cancelled">("good");
  const [seen, setSeen] = useState(false);
  const good = kind === "good";
  return (
    <div className="grid gap-4 md:grid-cols-2">
      <Panel>
        <Segmented label="Which bill" value={kind} onChange={(v) => { setKind(v); setSeen(false); }} options={[{ value: "good", label: "An ordinary bill" }, { value: "cancelled", label: "A cancelled one" }]} className="mb-5" />
        <div className="mx-auto max-w-[320px] rounded-row bg-paper p-6 text-center">
          <p className="font-medium">Annai Medicals</p>
          <p className="text-[14px] text-ink-3">RT/2627/000417, 24 Dec 2026</p>
          <div className="relative mx-auto my-5 w-[150px] overflow-hidden">
            <svg viewBox={`0 0 ${QR_SIZE} ${QR_SIZE}`} role="img" aria-label="Sample QR code" shapeRendering="crispEdges" className="block w-full fill-ink"><path d={QR_PATH} /></svg>
            {seen && <motion.span key={kind} aria-hidden className="absolute inset-x-0 h-1 bg-mint" initial={{ top: "-4%" }} animate={{ top: "104%" }} transition={{ duration: 0.8, ease: "easeInOut" }} />}
          </div>
          <Button className="w-full" onClick={() => setSeen(true)} disabled={seen}>Scan the code</Button>
        </div>
      </Panel>
      <Panel className="flex min-h-[420px] flex-col">
        <h3 className="px-1 font-medium">What the phone shows</h3>
        <div aria-live="polite" className="flex grow flex-col">
          <AnimatePresence mode="wait" initial={false}>
            {seen ? (
              <motion.div key={kind} initial={{ opacity: 0, y: 24 }} animate={{ opacity: 1, y: 0, transition: { delay: 0.6, duration: 0.45, ease: [0.16, 1, 0.3, 1] } }} exit={{ opacity: 0 }} transition={{ duration: 0.15 }}>
                <p className={cn("mt-3 flex items-center gap-3 rounded-row px-4 py-4 font-medium", good ? "bg-green-wash text-green" : "bg-red-wash text-red")}><Icon name={good ? "check" : "close"} className="size-5 shrink-0" />{good ? "This is a genuine invoice." : "This invoice was cancelled."}</p>
                <Row a="Invoice" b="RT/2627/000417" /><Row a="Date" b="24 Dec 2026" /><Row a="Shop" b="Annai Medicals" />
                <TotalBar a="Total" b="₹253.20" />
                <p className="mt-4 px-1 text-[15px] text-ink-3">No customer name. No medicines.</p>
              </motion.div>
            ) : <motion.p key="wait" exit={{ opacity: 0 }} transition={{ duration: 0.15 }} className="m-auto max-w-[24ch] text-center text-ink-3">Scan the code on the bill to see the answer here.</motion.p>}
          </AnimatePresence>
        </div>
      </Panel>
    </div>
  );
}
