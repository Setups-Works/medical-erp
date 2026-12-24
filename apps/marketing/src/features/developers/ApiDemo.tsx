"use client";

import { MotionConfig, motion } from "motion/react";
import { useEffect, useRef, useState } from "react";
import { Button } from "@/components/ui/Button";
import { calls } from "@/content/connect";
import { cn } from "@/lib/cn";

const ease = [0.16, 1, 0.3, 1] as const;
type Reply = { status: string; text: string; note: string; bad?: boolean };

/** JSON or HTTP text with its names and values in the site's own colours. */
function Code({ text }: { text: string }) {
  const parts = text.split(/("(?:[^"\\]|\\.)*"\s*:|"(?:[^"\\]|\\.)*"|\btrue\b|\bfalse\b|\b(?:GET|POST)\b)/);
  return <>{parts.map((s, i) => <span key={i} className={i % 2 === 0 ? undefined : /^(GET|POST)$|:$/.test(s) ? "font-medium text-green" : "text-amber"}>{s}</span>)}</>;
}

/** Four real calls. Take a permission away from the key and the call is refused; send an order twice and there is still one. */
export function ApiDemo() {
  const [at, setAt] = useState(2);
  const [scopes, setScopes] = useState<ReadonlySet<string>>(new Set(calls.map((c) => c.scope)));
  const [reply, setReply] = useState<Reply | null>(null);
  const [busy, setBusy] = useState(false);
  const [sends, setSends] = useState(0);
  const timer = useRef(0);
  useEffect(() => () => clearTimeout(timer.current), []);
  const c = calls[at]!;
  const clear = () => { clearTimeout(timer.current); setBusy(false); setReply(null); setSends(0); };
  const toggle = (s: string) => { const next = new Set(scopes); if (!next.delete(s)) next.add(s); setScopes(next); clear(); };
  const send = () => {
    setBusy(true);
    const n = sends + 1;
    timer.current = window.setTimeout(() => {
      setBusy(false);
      if (!scopes.has(c.scope)) return setReply({ status: "403 Refused", bad: true, text: `{\n  "status": 403,\n  "code": "API_SCOPE_MISSING"\n}`, note: `This key may not use ${c.scope}. Switch it on and send again.` });
      setSends(n);
      setReply({ status: c.method === "POST" ? "201 Created" : "200 OK", text: c.answer, note: c.method === "POST" ? (n > 1 ? `Sent ${n} times with the same key. Still one order.` : "Send it again. You won’t get a second order.") : "Amounts are text, so nothing is lost in rounding." });
    }, 520);
  };
  const request = `${c.method} ${c.path}\nAuthorization: Bearer <token>${c.method === "POST" ? "\nIdempotency-Key: 7f0c2b1e…" : ""}${c.body ? `\n\n${c.body}` : ""}`;
  const pre = "overflow-x-auto font-mono text-[13.5px] leading-[1.65] whitespace-pre sm:text-[14.5px]";
  return (
    <MotionConfig reducedMotion="user">
      <div className="grid grid-cols-[minmax(0,1fr)] gap-4 rounded-panel bg-soft p-4 sm:p-6 lg:grid-cols-[minmax(0,3fr)_minmax(0,8fr)] lg:gap-6 lg:p-8">
        <div>
          <p className="px-1 text-[17px] font-medium">What the key may do</p>
          <ul className="mt-3 grid gap-2">
            {calls.map((x, i) => {
              const on = scopes.has(x.scope);
              return (
                <li key={x.id} className={cn("flex items-center rounded-row transition-colors", i === at ? "bg-green text-paper" : "bg-paper")}>
                  <button type="button" aria-pressed={i === at} onClick={() => { setAt(i); clear(); }} className="min-h-[66px] min-w-0 grow rounded-row px-4 text-left"><span className="block text-[17px] font-medium">{x.label}</span><span className={cn("block font-mono text-[13px]", i === at ? "text-mint" : "text-ink-3")}>{x.scope}</span></button>
                  <button type="button" role="switch" aria-checked={on} aria-label={`Allow ${x.scope}`} onClick={() => toggle(x.scope)} className="grid min-h-12 shrink-0 place-items-center px-3.5"><span className={cn("flex h-7 w-12 rounded-full p-0.5 transition-colors", on ? "justify-end bg-mint" : "bg-ink-3/50")}><motion.span layout transition={{ type: "spring", stiffness: 500, damping: 36 }} className={cn("size-6 rounded-full", on ? "bg-green-deep" : "bg-paper")} /></span></button>
                </li>
              );
            })}
          </ul>
        </div>
        <div className="grid grid-cols-[minmax(0,1fr)] overflow-hidden rounded-card bg-paper md:grid-cols-2">
          <div className="flex flex-col p-5 sm:p-7">
            <p className="font-medium">Your program asks</p>
            <pre tabIndex={0} aria-label="Request" translate="no" className={cn(pre, "mt-4 min-h-[168px]")}><Code text={request} /></pre>
            <Button onClick={send} disabled={busy} className="mt-auto w-full">{reply && c.method === "POST" && !reply.bad ? "Send the same order again" : "Send"}</Button>
          </div>
          <div aria-live="polite" className="flex min-h-[360px] flex-col border-line bg-green-wash p-5 sm:p-7 md:min-h-[440px]">
            <p className="flex min-h-7 items-center justify-between gap-3 font-medium">Marunthagam answers{reply && <span className={cn("rounded-full px-3 py-0.5 text-[14px]", reply.bad ? "bg-red-wash text-red" : "bg-green text-paper")}>{reply.status}</span>}</p>
            {reply ? (
              <motion.div key={at + reply.status} initial={{ opacity: 0, y: 14 }} animate={{ opacity: 1, y: 0 }} transition={{ duration: 0.45, ease }} className="flex grow flex-col">
                <pre translate="no" className={cn(pre, "mt-4")}><Code text={reply.text} /></pre>
                <p className="mt-auto pt-5 text-[16px] font-medium">{reply.note}</p>
              </motion.div>
            ) : <p className="m-auto max-w-[24ch] text-center text-ink-2">{busy ? "One moment" : "Press Send. Then take the permission away and try again."}</p>}
          </div>
        </div>
      </div>
    </MotionConfig>
  );
}
