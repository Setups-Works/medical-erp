"use client";

import { motion } from "motion/react";
import { useState } from "react";
import { Button } from "@/components/ui/Button";
import { Panel, PanelHead, Row, Tag } from "@/components/ui/Panel";

const branches = [["Main Road", 18], ["Temple Street", 7], ["Station Road", 11]] as const;
const bills = [["RT/2627/000388", "18 Dec, Main Road", 2], ["RT/2627/000391", "18 Dec, Station Road", 1], ["RT/2627/000402", "21 Dec, Main Road", 1]] as const;

/** One press: the batch stops selling everywhere and the bills it went out on are listed. */
export function RecallDemo() {
  const [blocked, setBlocked] = useState(false);
  return (
    <div className="grid gap-4 md:grid-cols-2">
      <Panel className="flex flex-col justify-between gap-6">
        <div>
          <PanelHead left="Cefimora 200, batch CF2291" right="36 strips on shelves" />
          {branches.map(([name, n]) => <Row key={name} a={name} note={`${n} strips`} b={<Tag tone={blocked ? "red" : "green"}>{blocked ? "Blocked" : "On sale"}</Tag>} />)}
        </div>
        <Button className="w-full" variant={blocked ? "outline" : "primary"} onClick={() => setBlocked(!blocked)}>{blocked ? "Start again" : "Recall this batch"}</Button>
      </Panel>
      <Panel>
        <PanelHead left="Who already has it" right={blocked ? "3 bills, 4 strips" : undefined} />
        <div aria-live="polite" className="min-h-[230px]">
          {blocked ? bills.map(([no, where, n], i) => (
            <motion.div key={no} initial={{ opacity: 0, x: 36 }} animate={{ opacity: 1, x: 0 }} transition={{ delay: i * 0.1, duration: 0.45, ease: [0.16, 1, 0.3, 1] }}><Row a={no} note={where} b={`${n} ${n === 1 ? "strip" : "strips"}`} /></motion.div>
          )) : <p className="px-1 pt-2 text-ink-3">Recall the batch to list the bills it went out on.</p>}
        </div>
      </Panel>
    </div>
  );
}
