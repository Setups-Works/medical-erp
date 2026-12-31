"use client";

import { AnimatePresence, motion } from "motion/react";
import { useState } from "react";
import { TotalBar } from "@/components/ui/Panel";
import { Segmented } from "@/components/ui/Segmented";
import { rupees } from "@/lib/money";

type Line = [ledger: string, debit: number, credit: number];
const DOCS: Record<"sale" | "purchase" | "receipt" | "return", { label: string; lines: Line[] }> = {
  sale: { label: "Counter bill", lines: [["Cash", 10920, 0], ["Sales", 0, 10400], ["Output CGST", 0, 260], ["Output SGST", 0, 260]] },
  purchase: { label: "Supplier bill", lines: [["Purchases", 1000000, 0], ["Input CGST", 25000, 0], ["Input SGST", 25000, 0], ["Kaveri Distributors", 0, 1050000]] },
  receipt: { label: "Money received", lines: [["Bank", 500000, 0], ["Kaveri Medicals", 0, 500000]] },
  return: { label: "Sales return", lines: [["Sales returns", 10400, 0], ["Output CGST", 260, 0], ["Output SGST", 260, 0], ["Cash", 0, 10920]] },
};
type DocId = keyof typeof DOCS;
const OPTIONS = (Object.keys(DOCS) as DocId[]).map((value) => ({ value, label: DOCS[value].label }));

export function PostingDemo() {
  const [doc, setDoc] = useState<DocId>("sale");
  const { lines } = DOCS[doc];
  return (
    <div className="rounded-panel bg-soft p-4 sm:p-7">
      <Segmented label="Document" options={OPTIONS} value={doc} onChange={setDoc} />
      <div className="mt-6 min-h-[290px] rounded-card bg-paper px-4 py-2 sm:px-6">
        <table className="w-full text-[16px]">
          <thead><tr className="text-[14px] text-ink-3"><th className="py-3 text-left font-normal">Ledger</th><th className="py-3 text-right font-normal">Debit</th><th className="py-3 text-right font-normal">Credit</th></tr></thead>
          <AnimatePresence mode="wait" initial={false}>
            <motion.tbody key={doc} className="num" exit={{ opacity: 0 }} transition={{ duration: 0.12 }}>
              {lines.map(([name, dr, cr], i) => (
                <motion.tr key={name} className="border-t border-line" initial={{ opacity: 0, y: 14 }} animate={{ opacity: 1, y: 0 }} transition={{ delay: i * 0.07, duration: 0.35 }}>
                  <td className="py-3.5 font-medium">{name}</td><td className="text-right">{dr ? rupees(dr) : ""}</td><td className="text-right">{cr ? rupees(cr) : ""}</td>
                </motion.tr>
              ))}
            </motion.tbody>
          </AnimatePresence>
        </table>
      </div>
      <TotalBar a="Debit and credit agree" b={rupees(lines.reduce((n, l) => n + l[1], 0))} tone="green" />
    </div>
  );
}
