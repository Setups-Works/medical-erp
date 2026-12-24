"use client";

import { motion } from "motion/react";
import { useState } from "react";
import { Icon } from "@/components/ui/Icon";
import { Segmented } from "@/components/ui/Segmented";
import { cn } from "@/lib/cn";

const OPTIONS = [{ value: "otc", label: "Over the counter" }, { value: "h", label: "Schedule H" }, { value: "h1", label: "Schedule H1" }, { value: "x", label: "Schedule X" }] as const;
type Id = (typeof OPTIONS)[number]["value"];
/* What the product asks for (FEATURES.md POS-06, CMP-01, CMP-02, CMP-03). Not legal advice. */
const NEEDS: { t: string; for: Id[] }[] = [
  { t: "Batch and expiry", for: ["otc", "h", "h1", "x"] },
  { t: "Doctor and prescription number", for: ["h", "h1", "x"] },
  { t: "Prescription image kept with the bill", for: ["h", "h1", "x"] },
  { t: "Patient’s name and address", for: ["h1", "x"] },
  { t: "Entry in the schedule register", for: ["h1", "x"] },
  { t: "Running balance of controlled stock", for: ["x"] },
];

export function ScheduleDemo() {
  const [id, setId] = useState<Id>("h1");
  return (
    <div className="rounded-panel bg-soft p-4 sm:p-7">
      <Segmented label="Schedule" options={OPTIONS} value={id} onChange={setId} />
      <ul className="mt-6 grid gap-2 md:grid-cols-2" aria-live="polite">
        {NEEDS.map((n) => {
          const on = n.for.includes(id);
          return (
            <motion.li key={n.t} animate={{ scale: on ? 1 : 0.98 }} className={cn("flex min-h-[74px] items-center gap-4 rounded-row px-4 text-[16px] transition-colors duration-300", on ? "bg-paper font-medium" : "text-ink-3")}>
              <span className={cn("grid size-8 shrink-0 place-items-center rounded-full transition-colors duration-300", on ? "bg-green text-paper" : "bg-soft-2")}><Icon name={on ? "check" : "minus"} className="size-4" /></span>
              {n.t}<span className="sr-only">{on ? ": required" : ": not required"}</span>
            </motion.li>
          );
        })}
      </ul>
      <p className="mt-4 text-[14px] text-ink-3">Shows how the product works, not legal advice. The pharmacist remains responsible.</p>
    </div>
  );
}
