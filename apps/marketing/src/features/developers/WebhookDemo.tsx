"use client";

import { AnimatePresence, MotionConfig, motion } from "motion/react";
import { useEffect, useState } from "react";
import { Button } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { Segmented } from "@/components/ui/Segmented";
import { events, waits } from "@/content/connect";
import { cn } from "@/lib/cn";

type State = "idle" | "trying" | "received" | "failed";

/** Something happens, a message goes out. If your program is down it is tried again and again, here in fast motion. */
export function WebhookDemo() {
  const [event, setEvent] = useState(events[0]!.code);
  const [up, setUp] = useState(false);
  const [state, setState] = useState<State>("idle");
  const [tries, setTries] = useState(0);
  const e = events.find((x) => x.code === event)!;
  useEffect(() => {
    if (state !== "trying") return;
    const t = setTimeout(() => {
      if (up) { setTries((n) => Math.min(n + 1, waits.length)); return setState("received"); }
      if (tries + 1 >= waits.length) { setTries(waits.length); return setState("failed"); }
      setTries(tries + 1);
    }, tries ? 1100 : 600);
    return () => clearTimeout(t);
  }, [state, tries, up]);
  const start = () => { setTries(0); setState("trying"); };
  const reset = () => { setTries(0); setState("idle"); };
  const says = { idle: "Ready when you are", trying: tries ? `No answer. Trying again, ${tries} so far` : "On its way", received: tries > 1 ? `Received on try ${tries}` : "Received at once", failed: "Failed, and kept for you to send again" }[state];
  return (
    <MotionConfig reducedMotion="user">
      <div className="rounded-panel bg-soft p-4 sm:p-6 lg:p-8">
        <Segmented label="What happened" value={event} onChange={(v) => { setEvent(v); reset(); }} options={events.map((x) => ({ value: x.code, label: x.label }))} />
        <div className="mt-5 grid grid-cols-[minmax(0,1fr)] items-stretch gap-3 md:grid-cols-[minmax(0,1fr)_120px_minmax(0,1fr)] md:gap-0">
          <div className="flex flex-col rounded-card bg-paper p-5 sm:p-7">
            <p className="text-[20px] font-semibold tracking-[-0.022em]">Marunthagam</p>
            <pre translate="no" tabIndex={0} aria-label="Message" className="mt-4 overflow-x-auto font-mono text-[13.5px] leading-[1.65]">{`{\n  "type": "${e.code}",\n  "recordId": "0193…",\n  "path": "${e.path}"\n}`}</pre>
            <p className="mt-4 text-[16px] text-ink-2">Signed, and without names or amounts. Your program fetches the rest with its key.</p>
            <Button onClick={start} disabled={state === "trying"} className="mt-5 self-start md:mt-auto">{state === "failed" ? "Send again" : e.label}</Button>
          </div>
          <div aria-hidden className="relative grid place-items-center max-md:h-16">
            <span className={cn("absolute rounded-full transition-colors duration-500 max-md:h-full max-md:w-1 md:h-1 md:w-full", state === "received" ? "bg-green" : "bg-soft-2")} />
            <AnimatePresence>{state === "trying" && <motion.span key={tries} initial={{ opacity: 0, x: -46 }} animate={{ opacity: [0, 1, 1, 0], x: 46 }} exit={{ opacity: 0 }} transition={{ duration: 0.9 }} className="relative grid size-12 place-items-center rounded-full bg-amber-pack"><Icon name="send" className="size-5" /></motion.span>}</AnimatePresence>
            {state === "received" && <motion.span initial={{ scale: 0.4, opacity: 0 }} animate={{ scale: 1, opacity: 1 }} className="relative grid size-12 place-items-center rounded-full bg-green text-paper"><Icon name="check" /></motion.span>}
          </div>
          <div className={cn("rounded-card p-5 transition-colors duration-500 sm:p-7", up ? "bg-green-wash" : "bg-amber-wash")}>
            <div className="flex items-center justify-between gap-4">
              <div><p className="text-[20px] font-semibold tracking-[-0.022em]">Your program</p><p className={up ? "text-green" : "text-amber"}>{up ? "Running" : "Switched off"}</p></div>
              <button type="button" role="switch" aria-checked={up} aria-label="Your program is running" onClick={() => setUp(!up)} className={cn("flex h-11 w-[76px] shrink-0 rounded-full p-1 transition-colors", up ? "justify-end bg-green" : "bg-ink-3")}><motion.span layout transition={{ type: "spring", stiffness: 500, damping: 36 }} className="size-9 rounded-full bg-paper" /></button>
            </div>
            <p aria-live="polite" className="mt-5 font-medium">{says}</p>
            <ol className="mt-3 grid gap-1.5">
              {waits.map((w, i) => {
                const done = i < tries;
                const good = state === "received" && i === tries - 1;
                return <li key={w} className={cn("flex min-h-9 items-center justify-between rounded-[10px] px-3.5 text-[15px] transition-colors duration-300", good ? "bg-green text-paper" : done ? "bg-paper" : "text-ink-3")}>{w}<span>{good ? "Received" : done ? "No answer" : ""}</span></li>;
              })}
            </ol>
          </div>
        </div>
      </div>
    </MotionConfig>
  );
}
