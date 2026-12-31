"use client";

import { AnimatePresence, motion, useInView, useReducedMotion } from "motion/react";
import { useEffect, useRef, useState } from "react";
import { Kbd } from "@/components/ui/Kbd";
import { Segmented } from "@/components/ui/Segmented";
import { keyGroups, type Key } from "@/content/keys";
import { cn } from "@/lib/cn";

const MODES = [{ value: "bill", label: "Bill" }, { value: "go", label: "Go to" }, { value: "new", label: "New" }] as const;
type Mode = (typeof MODES)[number]["value"];

const letters = (i: number) => Object.fromEntries(keyGroups[i]!.keys.map((x) => [x.k.at(-1)!, x]));
const single = Object.fromEntries(keyGroups[0]!.keys.filter((x) => x.k[0] !== "+" && x.k[0] !== "?" && !x.k.includes("↑ ↓")).map((x) => [x.k.at(-1)!, x]));
/** For each mode, what the key with that label does. */
const MAPS: Record<Mode, Record<string, Key>> = { bill: single, go: letters(2), new: letters(3) };
const FIRST: Record<Mode, string> = { bill: "F10", go: "K", new: "S" };
const HINT: Record<Mode, string> = { bill: "Everything a bill needs, under your fingers.", go: "Press G, then a letter, and the screen opens.", new: "Press N, then a letter, to start a new one." };

/** Fifteen units a row. A plain string is one unit wide. */
const ROWS: (string | [string, number])[][] = [
  [["Esc", 1.5], "F1", "F2", "F3", "F4", "F5", "F6", "F7", "F8", "F9", "F10", "F11", "F12", ["Del", 1.5]],
  ["`", "1", "2", "3", "4", "5", "6", "7", "8", "9", "0", "-", "=", ["⌫", 2]],
  [["Tab", 1.5], ..."QWERTYUIOP[]", ["\\", 1.5]],
  [["Caps", 1.75], ..."ASDFGHJKL;'", ["Enter", 2.25]],
  [["Shift", 2.25], ..."ZXCVBNM,./", ["Shift ", 2.75]],
  [["Ctrl", 1.5], ["Alt", 1.5], ["", 7], ["Alt ", 1], "←", "↑", "↓", "→"],
];

/** A drawn keyboard. Click a lit key, or click once and use your own: F-keys, G or N and a letter. Esc goes back to the bill. */
export function KeyboardDemo() {
  const [mode, setMode] = useState<Mode>("bill");
  const [key, setKey] = useState("F2");
  const [touched, setTouched] = useState(false);
  const root = useRef<HTMLDivElement>(null);
  const seen = useInView(root, { once: true, amount: 0.5 });
  const still = useReducedMotion();
  const map = MAPS[mode];
  const now = map[key] ?? map[FIRST[mode]]!;

  // One short tour of a bill, then it rests.
  useEffect(() => {
    if (!seen || still || touched) return;
    const t = ["F3", "F9", "F10"].map((k, i) => setTimeout(() => setKey(k), 1500 * (i + 1)));
    return () => t.forEach(clearTimeout);
  }, [seen, still, touched]);

  const pick = (k: string) => { setTouched(true); setKey(k); };
  const change = (m: Mode) => { setTouched(true); setMode(m); setKey(FIRST[m]); };
  const onKeyDown = (e: React.KeyboardEvent) => {
    const letter = e.code.startsWith("Key") ? e.code.slice(3) : e.key === "Delete" ? "Del" : e.key;
    const held = e.altKey || e.ctrlKey || e.metaKey;
    if (/^F\d+$/.test(letter)) {
      if (!MAPS.bill[letter]) return;
      e.preventDefault(); setMode("bill"); pick(letter);
    } else if (mode !== "bill" && letter === "Escape") { e.preventDefault(); change("bill"); }
    else if (mode === "bill" && !held && (letter === "G" || letter === "N")) { e.preventDefault(); change(letter === "G" ? "go" : "new"); }
    else if (mode === "bill" ? held && single[letter]?.k[0] === (e.altKey ? "Alt" : "Ctrl") : !held && map[letter]) { e.preventDefault(); pick(letter); }
  };

  const cap = "grid h-full place-items-center rounded-[clamp(5px,0.8cqw,12px)] font-medium transition-[transform,background-color,color,box-shadow] duration-200";
  return (
    <div ref={root} onKeyDown={onKeyDown} className="grid select-none grid-cols-[minmax(0,1fr)] gap-6 rounded-panel bg-soft p-5 sm:p-8 lg:grid-cols-[minmax(0,3fr)_minmax(0,8fr)] lg:items-center lg:gap-10">
      <div className="flex flex-col items-start lg:h-full">
        <Segmented label="What the keys do" options={MODES} value={mode} onChange={change} />
        <p className="mt-3 text-[15px] text-ink-3">{HINT[mode]}</p>
        <div aria-live="polite" className="mt-6 min-h-[128px] w-full lg:mt-auto">
          <AnimatePresence mode="popLayout" initial={false}>
            <motion.div key={mode + now.t} initial={{ opacity: 0, y: 26 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0, y: -18 }} transition={{ duration: 0.45, ease: [0.16, 1, 0.3, 1] }}>
              <Kbd keys={now.k} className="h-12 min-w-12 rounded-[14px] px-3.5 text-[20px] font-semibold" />
              <p className="mt-3.5 text-[clamp(1.6rem,2.3vw,2.15rem)] leading-[1.08] font-semibold tracking-[-0.034em]">{now.t}</p>
            </motion.div>
          </AnimatePresence>
        </div>
      </div>

      <div className="@container max-sm:hidden">
        <div className="grid gap-[0.7cqw] rounded-[clamp(16px,2.6cqw,30px)] bg-soft-2 p-[1.5cqw]">
          {ROWS.map((row, r) => (
            <div key={r} className="flex h-[6cqw] gap-[0.7cqw]">
              {row.map((c) => {
                const [label, w] = typeof c === "string" ? [c, 1] : c;
                const act = map[label];
                const on = act === now;
                const helper = !on && now.k.length > 1 && now.k.slice(0, -1).includes(label);
                const text = label.length > 3 || /^F\d/.test(label) ? "text-[1.45cqw]" : "text-[1.85cqw]";
                return (
                  <span key={label} style={{ flex: `${w} 1 0` }} className="min-w-0">
                    {act ? (
                      <button type="button" aria-label={`${act.k.join(" ")}, ${act.t}`} aria-pressed={on} onClick={() => pick(label)}
                        className={cn(cap, text, "w-full", on ? "translate-y-[0.3cqw] bg-green text-paper" : helper ? "translate-y-[0.3cqw] bg-green-lift text-paper" : "bg-mint text-green-deep shadow-[0_0.4cqw_0_var(--color-mint-2)] hover:bg-green-wash")}>{label}</button>
                    ) : (
                      <span aria-hidden className={cn(cap, text, helper ? "translate-y-[0.3cqw] bg-green-lift text-paper" : "bg-paper text-ink-3 shadow-[0_0.4cqw_0_var(--color-line)]")}>{label.trim()}</span>
                    )}
                  </span>
                );
              })}
            </div>
          ))}
        </div>
      </div>
      <div className="grid grid-cols-5 gap-2 sm:hidden">
        {Object.entries(map).map(([label, act]) => <button key={label} type="button" aria-label={`${act.k.join(" ")}, ${act.t}`} aria-pressed={act === now} onClick={() => pick(label)} className={cn("h-12 rounded-[14px] font-medium transition-colors", act === now ? "bg-green text-paper" : "bg-mint text-green-deep")}>{label}</button>)}
      </div>
    </div>
  );
}
