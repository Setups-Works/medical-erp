"use client";

import { motion } from "motion/react";
import { useRef, useState } from "react";
import { useTyped } from "@/components/motion/useTyped";
import { Icon } from "@/components/ui/Icon";
import { cn } from "@/lib/cn";

/* Salts are real. Brands and makers are invented. */
const LIST = [
  ["Pantoveda 40", "Pantoprazole 40 mg", "Aruvi Labs", "Tablet", "Strip of 15"],
  ["Pantoveda D", "Pantoprazole 40 mg + Domperidone 30 mg", "Aruvi Labs", "Capsule", "Strip of 10"],
  ["Panrelief 650", "Paracetamol 650 mg", "Neithal Remedies", "Tablet", "Strip of 10"],
  ["Zerinova 10", "Cetirizine 10 mg", "Kurinji Healthcare", "Tablet", "Strip of 10"],
  ["Telmivora 40", "Telmisartan 40 mg", "Mullai Pharma", "Tablet", "Strip of 15"],
  ["Azimaru 500", "Azithromycin 500 mg", "Kurinji Healthcare", "Tablet", "Strip of 5"],
  ["Metvaigai 500", "Metformin 500 mg", "Mullai Pharma", "Tablet", "Strip of 20"],
  ["Coldarin Syrup", "Chlorpheniramine 2 mg + Phenylephrine 5 mg", "Neithal Remedies", "Syrup", "Bottle of 60 ml"],
] as const;
const FIELDS = ["Salt", "Maker", "Form", "Pack"];

/** Adding a medicine: type a few letters, pick it, and the form fills itself. Tax and schedule stay for a person to confirm. */
export function AddMedicineDemo() {
  const { ref, value, type } = useTyped("pan");
  const [picked, setPicked] = useState<(typeof LIST)[number] | null>(null);
  const input = useRef<HTMLInputElement>(null);
  const first = useRef<HTMLUListElement>(null);
  const q = value.trim().toLowerCase();
  const found = q.length < 2 ? [] : LIST.filter((m) => `${m[0]} ${m[1]}`.toLowerCase().includes(q)).slice(0, 3);
  const move = (e: React.KeyboardEvent, i: number) => {
    const rows = first.current?.querySelectorAll("button");
    if (e.key === "ArrowDown") { e.preventDefault(); rows?.[i + 1]?.focus(); }
    if (e.key === "ArrowUp") { e.preventDefault(); if (i <= 0) input.current?.focus(); else rows?.[i - 1]?.focus(); }
  };
  return (
    <div ref={ref} className="rounded-panel bg-paper p-5 shadow-float sm:p-8">
      <p className="text-[22px] font-semibold tracking-[-0.025em]">Add a medicine</p>
      <label className="mt-4 flex h-14 items-center gap-3 rounded-row bg-soft px-4 focus-within:outline-2 focus-within:outline-green">
        <Icon name="search" className="size-5 text-green" /><span className="sr-only">Medicine name or salt</span>
        <input ref={input} value={picked ? picked[0] : value} onChange={(e) => { setPicked(null); type(e.target.value); }} onKeyDown={(e) => move(e, -1)} placeholder="Name or salt" autoComplete="off" spellCheck={false} className="h-full min-w-0 flex-1 bg-transparent text-[18px] font-medium outline-none placeholder:font-normal placeholder:text-ink-3" />
        {picked && <button type="button" onClick={() => { setPicked(null); type(""); input.current?.focus(); }} className="grid min-h-11 place-items-center px-2 text-[15px] font-medium text-green">Clear</button>}
      </label>
      <div className="mt-3 h-[330px]" aria-live="polite">
        {picked ? (
          <>
            <dl>
              {FIELDS.map((f, i) => (
                <motion.div key={picked[0] + f} initial={{ opacity: 0, x: -14 }} animate={{ opacity: 1, x: 0 }} transition={{ delay: 0.09 * i, duration: 0.45, ease: [0.16, 1, 0.3, 1] }} className="flex min-h-[46px] items-center justify-between gap-4 border-b border-line text-[16px]">
                  <dt className="text-ink-3">{f}</dt><dd className="flex min-w-0 items-center gap-2 text-right leading-tight font-medium">{picked[i + 1]}<Icon name="check" className="size-4 shrink-0 text-green" /></dd>
                </motion.div>
              ))}
            </dl>
            <motion.div initial={{ opacity: 0 }} animate={{ opacity: 1 }} transition={{ delay: 0.5 }} className="mt-5">
              <p className="text-[15px] font-medium">You confirm these before it’s saved</p>
              <div className="mt-2.5 grid grid-cols-3 gap-2 text-center text-[15px] text-amber">{["HSN", "GST rate", "Schedule"].map((x) => <span key={x} className="rounded-row bg-amber-wash px-1 py-3 font-medium">{x}</span>)}</div>
            </motion.div>
          </>
        ) : (
          <ul ref={first} className="grid gap-2">
            {found.map((m, i) => (
              <motion.li key={m[0]} initial={{ opacity: 0, y: 14 }} animate={{ opacity: 1, y: 0 }} transition={{ delay: i * 0.05, duration: 0.4, ease: [0.16, 1, 0.3, 1] }}>
                <button type="button" onClick={() => setPicked(m)} onKeyDown={(e) => move(e, i)} className={cn("flex min-h-[84px] w-full items-center justify-between gap-4 rounded-row px-4 py-3 text-left transition-colors hover:bg-green-wash", i === 0 ? "bg-green-wash" : "bg-soft")}>
                  <span className="min-w-0"><span className="block text-[17px] font-medium">{m[0]}</span><span className="block text-[14px] leading-snug text-ink-3">{m[1]}. {m[4]}, {m[2]}</span></span>
                  <Icon name="plus" className="size-6 shrink-0 text-green" />
                </button>
              </motion.li>
            ))}
            {found.length === 0 && <li className="px-1 py-3 text-ink-2">{q.length < 2 ? "Type two letters. This sample has eight medicines: try zer, telmi or met." : "Not in this sample. In the app you can always type the details yourself."}</li>}
          </ul>
        )}
      </div>
      <p className="mt-3 text-[14px] text-ink-3">Sample names. Real salts.</p>
    </div>
  );
}
