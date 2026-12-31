"use client";

import { AnimatePresence, MotionConfig, motion } from "motion/react";
import { useEffect, useRef, useState } from "react";
import { Button } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { rupees } from "@/lib/money";
import { cn } from "@/lib/cn";

type Bill = { id: number; amount: number; number?: number };
const AMOUNTS = [19000, 10920, 6450, 32780, 8800, 14360];
const START: Bill[] = [{ id: 1, amount: 24150, number: 416 }, { id: 2, amount: 7600, number: 417 }, { id: 3, amount: 41200, number: 418 }];
const ease = [0.16, 1, 0.3, 1] as const;
const spring = { type: "spring", duration: 0.7, bounce: 0.22 } as const;
/** How long one bill takes to cross the cable. */
const SEND = 620;

/** The cable between the counter and the records: a plug and a socket that part when the line is down. */
function Cable({ online, sending }: { online: boolean; sending?: number }) {
  const line = { fill: "none", stroke: "currentColor", strokeWidth: 7, strokeLinecap: "round" } as const;
  return (
    <svg viewBox="0 0 240 150" className={cn("block w-full overflow-visible transition-colors duration-500", online ? "text-green" : "text-ink")}>
      <motion.path {...line} initial={false} animate={{ d: online ? "M-14 75 C 20 75 40 75 78 75" : "M-14 75 C 14 75 22 104 48 104" }} transition={spring} />
      <motion.path {...line} initial={false} animate={{ d: online ? "M254 75 C 220 75 200 75 162 75" : "M254 75 C 230 75 222 56 194 56" }} transition={spring} />
      <motion.g initial={false} animate={online ? { x: 0, y: 0, rotate: 0 } : { x: -30, y: 29, rotate: -7 }} transition={spring}>
        <path d="M114 62h16M114 88h16" stroke="var(--color-ink-3)" strokeWidth={7} strokeLinecap="round" />
        <rect x={74} y={47} width={42} height={56} rx={15} fill="currentColor" />
      </motion.g>
      <motion.g initial={false} animate={online ? { x: 0, y: 0, rotate: 0 } : { x: 32, y: -19, rotate: 5 }} transition={spring}>
        <rect x={121} y={43} width={45} height={64} rx={17} fill="currentColor" />
        <path d="M133 62h9M133 88h9" stroke="var(--color-paper)" strokeOpacity={0.55} strokeWidth={6} strokeLinecap="round" />
      </motion.g>
      {sending !== undefined && <motion.rect key={sending} y={63} width={34} height={24} rx={7} fill="var(--color-amber-pack)" initial={{ x: -20, opacity: 0 }} animate={{ x: 226, opacity: [0, 1, 1, 0] }} transition={{ duration: SEND / 1000, ease: "easeInOut" }} />}
    </svg>
  );
}

/** Pull the plug and bills wait at the counter as provisional slips. Plug it in and they cross one by one and get their numbers. */
export function OfflineDemo() {
  const [online, setOnline] = useState(true);
  const [bills, setBills] = useState<Bill[]>(START);
  const next = useRef(4);
  const waiting = bills.filter((b) => !b.number);
  const sent = bills.filter((b) => b.number);
  const first = waiting[0]?.id;

  useEffect(() => {
    if (!online || first === undefined) return;
    const t = window.setTimeout(() => setBills((all) => {
      const number = Math.max(...all.map((b) => b.number ?? 0)) + 1;
      return all.map((b) => (b.id === first ? { ...b, number } : b));
    }), SEND);
    return () => clearTimeout(t);
  }, [online, first]);

  const add = () => {
    const id = next.current++;
    setBills((all) => [...all.slice(-11), { id, amount: AMOUNTS[id % AMOUNTS.length]!, number: undefined }]);
  };
  const toggle = () => setOnline((v) => !v);
  const title = online ? (waiting.length ? "Back online. Catching up." : "Connected") : "Offline. Still billing.";
  const note = online ? (waiting.length ? "Bills go across in order, each one once." : "Every bill has its number.") : waiting.length ? `${waiting.length} ${waiting.length === 1 ? "bill is" : "bills are"} safe on the counter computer.` : "Go on, save a bill. The counter doesn’t mind.";

  return (
    <MotionConfig reducedMotion="user">
      <div className={cn("select-none rounded-panel p-5 transition-colors duration-700 sm:p-8 lg:p-10", online ? "bg-green-wash" : "bg-amber-wash")}>
        <div className="flex items-start justify-between gap-5">
          <div aria-live="polite" className="min-h-[92px] sm:min-h-[76px]">
            <AnimatePresence mode="popLayout" initial={false}>
              <motion.p key={title} initial={{ opacity: 0, y: 18 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0, y: -14 }} transition={{ duration: 0.45, ease }} className="text-[clamp(1.5rem,2.9vw,2.4rem)] leading-[1.08] font-semibold tracking-[-0.036em]">{title}</motion.p>
            </AnimatePresence>
            <p className="mt-1.5 text-ink-2">{note}</p>
          </div>
          <button type="button" role="switch" aria-checked={online} aria-label="Internet" onClick={toggle} className={cn("flex h-12 w-[88px] shrink-0 items-center rounded-full p-1.5 transition-colors duration-300", online ? "justify-end bg-green" : "justify-start bg-ink")}>
            <motion.span layout transition={spring} className="grid size-9 place-items-center rounded-full bg-paper text-ink"><Icon name={online ? "wifi" : "wifiOff"} /></motion.span>
          </button>
        </div>

        <div className="mt-4 grid grid-cols-[minmax(0,1fr)] items-center lg:grid-cols-[minmax(0,1fr)_minmax(130px,220px)_minmax(0,1fr)]">
          <div className="relative z-10 flex h-[312px] flex-col rounded-[28px] bg-paper p-5 sm:p-6">
            <p className="flex items-baseline justify-between gap-4"><span className="text-[19px] font-semibold tracking-[-0.02em]">The counter</span><span className="num text-[15px] text-ink-3">{waiting.length} waiting</span></p>
            <div className="relative flex grow items-center pr-12 xl:pr-3">
              <AnimatePresence mode="popLayout" initial={false}>
                {waiting.slice(-4).map((b) => (
                  <motion.div key={b.id} layout initial={{ opacity: 0, y: 46, rotate: 0 }} animate={{ opacity: 1, y: 0, rotate: ((b.id * 5) % 7) - 3 }} exit={{ opacity: 0, x: 60 }} transition={{ duration: 0.5, ease }} className="max-w-[98px] min-w-0 flex-1 [filter:drop-shadow(-2px_2px_3px_#00000024)]">
                    <div className="slip-edge w-[106px] rounded-t-[12px] bg-amber-wash px-3 pt-3.5 pb-6">
                      <span className="block text-[12px] text-amber">Provisional</span><span className="num mt-0.5 block text-[17px] font-semibold tracking-[-0.02em]">{rupees(b.amount)}</span>
                      <span aria-hidden className="mt-3 block h-1.5 rounded-full bg-amber-pack/45" /><span aria-hidden className="mt-1.5 block h-1.5 w-2/3 rounded-full bg-amber-pack/45" />
                    </div>
                  </motion.div>
                ))}
              </AnimatePresence>
              {waiting.length === 0 && <p className="absolute inset-0 grid place-items-center text-ink-3">{online ? "Nothing waiting" : "Bills will wait here"}</p>}
            </div>
            <Button onClick={add} className="w-full">Save a bill</Button>
          </div>

          {/* The plug can be pulled too. The switch above is the control for keyboards and screen readers. */}
          <div aria-hidden onClick={toggle} className="mx-auto w-[210px] cursor-pointer py-3 text-center lg:w-full">
            <Cable online={online} sending={online ? first : undefined} />
            <span className="text-[15px] font-medium text-ink-2">{online ? "Pull the plug" : "Plug it in"}</span>
          </div>

          <div className="relative z-10 h-[312px] rounded-[28px] bg-paper p-5 sm:p-6">
            <p className="flex items-baseline justify-between gap-4"><span className="text-[19px] font-semibold tracking-[-0.02em]">Your records</span><span className="num text-[15px] text-ink-3">{sent.length ? sent.at(-1)!.number! - 415 : 0} numbered</span></p>
            <ul className="mt-3 h-[224px] overflow-hidden">
              <AnimatePresence mode="popLayout" initial={false}>
                {sent.slice(-4).map((b) => (
                  <motion.li key={b.id} layout initial={{ opacity: 0, x: -50 }} animate={{ opacity: 1, x: 0 }} exit={{ opacity: 0, y: -20 }} transition={{ duration: 0.5, ease }} className="flex h-14 items-center gap-3 border-t border-line">
                    <span className="grid size-7 shrink-0 place-items-center rounded-full bg-green-wash text-green"><Icon name="check" className="size-4" /></span><span className="num font-medium">{rupees(b.amount)}</span><span className="num ml-auto text-[15px] text-ink-3">26-27/{String(b.number).padStart(6, "0")}</span>
                  </motion.li>
                ))}
              </AnimatePresence>
            </ul>
          </div>
        </div>
      </div>
    </MotionConfig>
  );
}
