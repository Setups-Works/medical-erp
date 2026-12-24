"use client";

import { useState } from "react";
import { cn } from "@/lib/cn";

/* From docs/design/POS_KEYBOARD.md. */
const KEYS = [
  { k: "F1", t: "Medicine information", d: "Reference notes for the medicine on the current line." },
  { k: "F2", t: "Find a medicine", d: "The cursor comes back here after every action, so you rarely need it." },
  { k: "F3", t: "Customer", d: "Type a mobile number. A new one offers to add the customer." },
  { k: "F4", t: "Doctor and prescription", d: "Opens by itself when a line needs it." },
  { k: "F6", t: "Hold the bill", d: "Park it and serve the next person." },
  { k: "F7", t: "Bring back a held bill", d: "Pick up exactly where you stopped." },
  { k: "F8", t: "Discount", d: "Up to the limit your role allows." },
  { k: "F9", t: "Payment", d: "Cash, UPI, card or credit, in any mix." },
  { k: "F10", t: "Save and print", d: "Pressing it twice never makes two bills." },
  { k: "F12", t: "Sales return", d: "Take goods back against the original bill." },
] as const;

export function KeyboardMap() {
  const [key, setKey] = useState<string>("F2");
  const active = KEYS.find((k) => k.k === key) ?? KEYS[1];
  return (
    <div className="on-dark rounded-panel bg-green-deep p-5 text-paper sm:p-9"
      onKeyDown={(e) => { if (KEYS.some((k) => k.k === e.key)) { e.preventDefault(); setKey(e.key); } }}>
      <div className="grid grid-cols-5 gap-2 sm:gap-3 lg:grid-cols-10">
        {KEYS.map(({ k, t }) => (
          <button key={k} type="button" aria-label={`${k}, ${t}`} aria-pressed={k === active.k} onClick={() => setKey(k)}
            className={cn("aspect-square rounded-[14px] text-[clamp(1rem,1.7vw,1.35rem)] font-semibold transition-[transform,background-color,color,box-shadow] duration-150",
              k === active.k ? "translate-y-1 bg-mint text-green-deep shadow-[0_1px_0_var(--color-mint-2)]" : "bg-green text-mint shadow-[0_5px_0_var(--color-green-edge)] hover:bg-green-lift")}>
            {k}
          </button>
        ))}
      </div>
      <div aria-live="polite" className="mt-9 min-h-[108px]">
        <p className="text-[clamp(1.7rem,3.4vw,2.9rem)] leading-tight font-semibold tracking-[-0.035em]">{active.t}</p>
        <p className="mt-2 text-[17px] text-mint">{active.d}</p>
      </div>
    </div>
  );
}
