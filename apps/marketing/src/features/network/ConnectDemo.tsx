"use client";

import { motion } from "motion/react";
import { useState } from "react";
import { Amount } from "@/components/motion/Amount";
import { Button } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { Row, Tag } from "@/components/ui/Panel";
import { Segmented } from "@/components/ui/Segmented";
import { cn } from "@/lib/cn";

/* The product's own format: 12 letters and digits without 0/O and 1/I/L, in fours (trade/domain/InviteCodes). */
const CODE = "K7QM-2XRA-9TBD";
const RATE = 7200;
const QTY = 20;
const steps = ["Make a code", "Enter the code", "Order", "Confirm", "Done"] as const;
const ease = [0.16, 1, 0.3, 1] as const;
const clean = (v: string) => v.toUpperCase().replace(/[^A-Z0-9]/g, "");

const Pop = ({ children, className }: { children: React.ReactNode; className?: string }) => (
  <motion.div initial={{ opacity: 0, y: 22 }} animate={{ opacity: 1, y: 0 }} transition={{ duration: 0.5, ease }} className={className}>{children}</motion.div>
);

/** A distributor and a shop side by side: code, link, order, answer. */
export function ConnectDemo() {
  const [step, setStep] = useState(0);
  const [typed, setTyped] = useState("");
  const [wrong, setWrong] = useState(false);
  const [show, setShow] = useState<"qty" | "status">("qty");
  const link = () => { if (clean(typed) === clean(CODE)) { setWrong(false); setStep(2); } else setWrong(true); };
  const reset = () => { setStep(0); setTyped(""); setWrong(false); };
  const side = (active: boolean) => cn("flex flex-col lg:min-h-[440px] rounded-card bg-paper p-5 transition-shadow duration-500 sm:p-7", active && "shadow-float");

  return (
    <div className="rounded-panel bg-soft p-4 sm:p-7">
      <ol className="mb-6 flex flex-wrap gap-x-6 gap-y-2 px-1 text-[15px]">
        {steps.slice(0, 4).map((s, i) => <li key={s} aria-current={i === step ? "step" : undefined} className={cn("flex items-center gap-2 transition-colors", i === step ? "font-medium text-green" : "text-ink-3")}>{i < step && <Icon name="check" className="size-4 text-green" />}{s}</li>)}
      </ol>
      <div className="grid items-stretch gap-3 lg:grid-cols-[minmax(0,1fr)_72px_minmax(0,1fr)] lg:gap-0">
        <div className={side(step === 0 || step === 3)}>
          <p className="flex items-center justify-between gap-3"><span className="h-card font-semibold">Kaveri Pharma</span><Tag>Distributor</Tag></p>
          {step === 0 && (
            <div className="mt-6 flex grow flex-col justify-between gap-6">
              <div>
                <p className="text-ink-2">Invite Annai Medicals to order from you.</p>
                <p className="mt-6 mb-2 text-[15px] font-medium">What they see of your stock</p>
                <Segmented label="What they see of your stock" value={show} onChange={setShow} options={[{ value: "qty", label: "The quantity" }, { value: "status", label: "In stock or not" }]} />
              </div>
              <Button onClick={() => setStep(1)} className="w-full">Make a code</Button>
            </div>
          )}
          {step === 1 && (
            <div className="mt-6">
              <p className="text-ink-2">Code for Annai Medicals. It works once, for 7 days.</p>
              <p className="mt-5 rounded-row bg-green-wash px-3 py-6 text-center font-mono text-[clamp(1.15rem,2.1vw,1.7rem)] font-medium text-green">
                <span className="sr-only">{CODE}</span>
                <span aria-hidden>{[...CODE].map((c, i) => <motion.span key={i} className="inline-block" initial={{ opacity: 0, y: 14 }} animate={{ opacity: 1, y: 0 }} transition={{ delay: i * 0.035, duration: 0.35, ease }}>{c}</motion.span>)}</span>
              </p>
              <p className="mt-4 text-[15px] text-ink-3">Read it out, or send it yourself. The software keeps only its fingerprint, so it can’t be looked up later.</p>
            </div>
          )}
          {step === 2 && <Pop className="mt-6"><Row a="Annai Medicals" note="Linked just now" b={<Tag tone="green">Linked</Tag>} className="bg-soft" /><p className="mt-4 text-[15px] text-ink-3">You will see their orders. Their stock, prices and customers stay private.</p></Pop>}
          {step >= 3 && (
            <div className="mt-4 flex grow flex-col justify-between gap-6">
              <Pop>
                <p className="mt-2 font-medium">Retailer orders</p>
                <Row a="Annai Medicals" note="Telmivora 40, 20 strips + 2 free" b={<Amount paise={RATE * QTY} />} className="bg-soft" />
                <Row a={step === 3 ? "Draft sales order" : "Sales order SO-0142"} note={step === 3 ? "Filled in by itself. Nothing to retype." : "On its way to picking"} b={<Tag tone={step === 3 ? "amber" : "green"}>{step === 3 ? "New" : "Confirmed"}</Tag>} className="bg-soft" />
              </Pop>
              {step === 3 && <Button onClick={() => setStep(4)} className="w-full">Confirm the order</Button>}
            </div>
          )}
        </div>

        <div aria-hidden className="relative mx-auto h-9 w-0.5 self-center overflow-hidden bg-line lg:h-0.5 lg:w-full">
          <motion.span className="absolute inset-0 origin-top-left bg-green" initial={false} animate={{ scale: step >= 2 ? 1 : 0 }} transition={{ duration: 0.7, ease }} />
        </div>

        <div className={side(step === 1 || step === 2 || step === 4)}>
          <p className="flex items-center justify-between gap-3"><span className="h-card font-semibold">Annai Medicals</span><Tag>Retail shop</Tag></p>
          {step === 0 && <p className="mt-6 text-ink-3">Waiting for a code from the distributor.</p>}
          {step === 1 && (
            <form className="mt-6 flex grow flex-col justify-between gap-6" onSubmit={(e) => { e.preventDefault(); link(); }}>
              <div>
                <label htmlFor="network-code" className="font-medium">Code from the distributor</label>
                <input id="network-code" value={typed} onChange={(e) => { setTyped(e.target.value); setWrong(false); }} autoComplete="off" maxLength={20} placeholder="XXXX-XXXX-XXXX" aria-invalid={wrong} aria-describedby="network-code-note"
                  className={cn("mt-2 h-14 w-full rounded-row bg-soft px-4 font-mono text-[18px] uppercase placeholder:text-ink-3", wrong && "shadow-[inset_0_0_0_2px_var(--color-red)]")} />
                <p id="network-code-note" role={wrong ? "alert" : undefined} className={cn("mt-2 text-[15px]", wrong ? "text-red" : "text-ink-3")}>{wrong ? "That code isn’t right. Check it against the distributor’s screen." : "Type the code shown by the distributor, with or without dashes."}</p>
                <button type="button" onClick={() => { setTyped(CODE); setWrong(false); }} className="mt-2 min-h-10 text-[15px] font-medium text-green underline underline-offset-4">Fill it in for me</button>
              </div>
              <Button type="submit" className="w-full">Link</Button>
            </form>
          )}
          {step === 2 && (
            <div className="mt-4 flex grow flex-col justify-between gap-6">
              <Pop>
                <p className="mt-2 font-medium">Kaveri Pharma’s price for you, live</p>
                <Row a="Telmivora 40" note={`10+1 scheme, ${show === "qty" ? "240 in stock" : "in stock"}`} b={<Amount paise={RATE} />} className="bg-soft" />
                <Row a="Pantoveda 40" note={`3% off, ${show === "qty" ? "30 in stock" : "in stock"}`} b={<Amount paise={8800} />} className="bg-soft" />
              </Pop>
              <Button onClick={() => setStep(3)} className="w-full">Order 20 Telmivora 40</Button>
            </div>
          )}
          {step >= 3 && (
            <div className="mt-4 flex grow flex-col justify-between gap-6">
              <Pop>
                <p className="mt-2 font-medium">Your orders</p>
                <Row a="Purchase order PO-0087" note="Kaveri Pharma, 20 strips + 2 free" b={<Tag tone={step === 3 ? "amber" : "green"}>{step === 3 ? "Sent" : "Confirmed"}</Tag>} className="bg-soft" />
                {step === 4 && <Pop><Row a="Their number" note="Quote this if you call them" b="SO-0142" className="bg-soft" /></Pop>}
              </Pop>
              {step === 4 && <Button variant="outline" onClick={reset} className="w-full">Start again</Button>}
            </div>
          )}
        </div>
      </div>
      <p className="sr-only" aria-live="polite">{["", "Code made. Enter it on the shop’s side.", "Linked. The shop can order now.", "Order received by the distributor.", "Order confirmed. The shop has the distributor’s number."][step]}</p>
    </div>
  );
}
