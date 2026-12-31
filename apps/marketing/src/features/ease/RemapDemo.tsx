"use client";

import { useState } from "react";
import { Button } from "@/components/ui/Button";
import { Kbd } from "@/components/ui/Kbd";
import { cn } from "@/lib/cn";

const START = [{ t: "Search everything", k: "Ctrl+K" }, { t: "Show or hide the menu", k: "Ctrl+B" }, { t: "Switch branch", k: "Ctrl+Alt+B" }, { t: "Lock the screen", k: "Ctrl+Alt+L" }];
/** Some of the keys a browser keeps for itself (apps/web/src/config/shortcuts.ts). */
const BROWSER = ["Ctrl+W", "Ctrl+T", "Ctrl+N", "Ctrl+R", "Ctrl+L", "Ctrl+Q", "F11", "F12"];
const TRY = ["Ctrl+Alt+J", "Ctrl+B", "Ctrl+W"];

/** Change a shortcut, as on the app's own page. A clash is refused and named. */
export function RemapDemo() {
  const [keys, setKeys] = useState(START);
  const [at, setAt] = useState(0);
  const [note, setNote] = useState("");
  const [bad, setBad] = useState(false);
  const row = keys[at]!;
  const set = (combo: string) => {
    const other = keys.find((x, i) => i !== at && x.k === combo);
    const why = BROWSER.includes(combo) ? `${combo} belongs to your browser.` : other ? `${combo} is already used for “${other.t}”.` : "";
    setBad(Boolean(why));
    setNote(why || `Done. ${combo} is now “${row.t}”.`);
    if (!why) setKeys(keys.map((x, i) => (i === at ? { ...x, k: combo } : x)));
  };
  const onKeyDown = (e: React.KeyboardEvent) => {
    const f = /^F\d+$/.test(e.key);
    const key = f ? e.key : /^(Key|Digit)/.test(e.code) ? e.code.slice(-1) : "";
    if (!key || (!f && !e.ctrlKey && !e.metaKey && !e.altKey)) return;
    e.preventDefault();
    set([e.ctrlKey || e.metaKey ? "Ctrl" : "", e.altKey ? "Alt" : "", e.shiftKey ? "Shift" : "", key].filter(Boolean).join("+"));
  };
  return (
    <div className="grid gap-4 rounded-panel bg-soft p-4 sm:p-7 md:grid-cols-2 md:gap-8">
      <div role="group" aria-label="Shortcut to change" className="grid content-start gap-2">
        {keys.map((x, i) => <button key={x.t} type="button" aria-pressed={i === at} onClick={() => { setAt(i); setNote(""); }} className={cn("flex min-h-16 items-center justify-between gap-3 rounded-row px-4 text-left font-medium transition-colors", i === at ? "bg-green text-paper" : "bg-paper hover:bg-green-wash")}>{x.t}<Kbd keys={x.k.split("+")} className="max-sm:h-8 max-sm:min-w-8 max-sm:px-1.5 max-sm:text-[13px]" /></button>)}
      </div>
      <div className="flex flex-col items-start gap-4 p-2">
        <div><p className="h-card font-semibold">{row.t}</p><p className="mt-1 text-ink-2">Pick the box and press new keys, or try one of these.</p></div>
        <button type="button" onKeyDown={onKeyDown} aria-label={`New keys for ${row.t}. Now ${row.k}`} className="grid min-h-24 w-full place-items-center rounded-card border-2 border-dashed border-mint-2 bg-paper p-4"><Kbd keys={row.k.split("+")} className="h-12 px-3.5 text-[18px]" /></button>
        <div className="flex flex-wrap gap-2">{TRY.map((c) => <Button key={c} variant="outline" onClick={() => set(c)} className="min-h-11 bg-paper px-4 text-[15px]">{c.replaceAll("+", " ")}</Button>)}</div>
        <p role="status" className={cn("min-h-[1.6em] font-medium", bad ? "text-red" : "text-green")}>{note}</p>
      </div>
    </div>
  );
}
